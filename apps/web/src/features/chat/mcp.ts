import { Client } from '@modelcontextprotocol/sdk/client';
import { StreamableHTTPClientTransport } from '@modelcontextprotocol/sdk/client/streamableHttp.js';
import { context, propagation, SpanKind, SpanStatusCode, trace } from '@opentelemetry/api';

const EVENT_MCP_SERVER_URL = process.env.EVENT_MCP_SERVER_URL || 'http://localhost:8082/mcp';
const BOOKING_MCP_SERVER_URL = process.env.BOOKING_MCP_SERVER_URL || 'http://localhost:8083/mcp';

const BLOCKED_TOOLS = new Set(['createEvent', 'deleteEvent']);
const REQUEST_OPTIONS = { timeout: 10_000 };

const tracer = trace.getTracer('web');

async function connect(url: string, headers: Record<string, string> = {}) {
  return tracer.startActiveSpan(`mcp.connect.${new URL(url).hostname}`, { kind: SpanKind.CLIENT }, async (span) => {
    span.setAttribute('mcp.server.url', url);
    const client = new Client({ name: 'pulsar-web', version: '1.0.0' });
    const tracedHeaders = { ...headers };
    propagation.inject(context.active(), tracedHeaders);

    try {
      await client.connect(new StreamableHTTPClientTransport(new URL(url), { requestInit: { headers: tracedHeaders } }), REQUEST_OPTIONS);
      const { tools } = await client.listTools(undefined, REQUEST_OPTIONS);
      return { client, tools: tools.filter(({ name }) => !BLOCKED_TOOLS.has(name)) };
    } catch (error) {
      span.setStatus({ code: SpanStatusCode.ERROR, message: String(error) });
      console.warn(`[Chat API] No tools from ${url}:`, error);
      await client.close().catch(() => {});
      return null;
    } finally {
      span.end();
    }
  });
}

async function callTool(client: Client, name: string, args: Record<string, unknown>): Promise<Record<string, unknown>> {
  return tracer.startActiveSpan(`mcp.tool.${name}`, { kind: SpanKind.CLIENT }, async (span) => {
    span.setAttribute('mcp.tool.name', name);
    try {
      const { content, isError } = await client.callTool({ name, arguments: args }, undefined, REQUEST_OPTIONS);
      return isError ? { error: content } : { output: content };
    } catch (error) {
      span.setStatus({ code: SpanStatusCode.ERROR, message: String(error) });
      console.error(`[Chat API] The tool ${name} failed:`, error);
      return { error: `The tool ${name} failed` };
    } finally {
      span.end();
    }
  });
}

export async function openTools(accessToken?: string) {
  const servers = await Promise.all([
    connect(EVENT_MCP_SERVER_URL),
    accessToken ? connect(BOOKING_MCP_SERVER_URL, { Authorization: `Bearer ${accessToken}` }) : null,
  ]);
  const connected = servers.filter((server) => server !== null);
  const clients = new Map(connected.flatMap(({ client, tools }) => tools.map(({ name }) => [name, client] as const)));

  return {
    declarations: connected.flatMap(({ tools }) => tools).map(({ name, description, inputSchema }) => ({
      name,
      description,
      parametersJsonSchema: inputSchema,
    })),
    call: async (name: string, args: Record<string, unknown>): Promise<Record<string, unknown>> => {
      const client = clients.get(name);
      return client ? callTool(client, name, args) : { error: `The tool ${name} is not available` };
    },
    close: () => Promise.allSettled(connected.map(({ client }) => client.close())),
  };
}
