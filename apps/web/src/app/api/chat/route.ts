import { Content, FunctionCallingConfigMode, GenerateContentConfig, GoogleGenAI } from '@google/genai';
import { context, propagation, SpanStatusCode, trace } from '@opentelemetry/api';
import { NextRequest, NextResponse } from 'next/server';
import { AuthenticatedUser } from '@/features/auth/types/auth';
import { ValidateTokenRequest, ValidateTokenResponse } from '@/features/auth/types/dtos/validate-token';
import { MAX_HISTORY_MESSAGES, MAX_MESSAGE_LENGTH } from '@/features/chat/limits';
import { openTools } from '@/features/chat/mcp';
import { buildSystemPrompt } from '@/features/chat/prompt';

const AUTH_SERVICE_URL = process.env.AUTH_SERVICE_URL || 'http://localhost:8081';

const MODEL = 'gemini-3.8-flash';
const MAX_BODY_BYTES = 1_000_000;
const MAX_TOOL_ROUNDS = 5;
const ANSWER_TIMEOUT_MS = 50_000;

const tracer = trace.getTracer('web');

interface ChatMessage {
  role: string;
  content: string;
}

interface ChatRequest {
  message: string;
  history: ChatMessage[];
}

async function readText(request: NextRequest): Promise<string | null> {
  const chunks: Uint8Array[] = [];
  let size = 0;
  for await (const chunk of request.body ?? []) {
    size += chunk.byteLength;
    if (size > MAX_BODY_BYTES) return null;
    chunks.push(chunk);
  }
  return Buffer.concat(chunks).toString();
}

function parseJson(text: string): unknown {
  try {
    return JSON.parse(text);
  } catch {
    return null;
  }
}

function isChatRequest(body: unknown): body is ChatRequest {
  const { message, history } = (body ?? {}) as Partial<ChatRequest>;
  return typeof message === 'string'
    && message.trim().length > 0
    && message.length <= MAX_MESSAGE_LENGTH
    && Array.isArray(history)
    && history.every((entry) => typeof entry?.content === 'string');
}

function toContents(history: ChatMessage[]): Content[] {
  const recent = history.slice(-MAX_HISTORY_MESSAGES);
  const firstQuestion = recent.findIndex(({ role }) => role === 'user');
  return firstQuestion < 0 ? [] : recent.slice(firstQuestion).map(({ role, content }) => ({
    role: role === 'user' ? 'user' : 'model',
    parts: [{ text: content.slice(0, MAX_MESSAGE_LENGTH) }],
  }));
}

async function getUser(accessToken: string | undefined): Promise<AuthenticatedUser | null> {
  if (!accessToken) return null;

  try {
    const headers: Record<string, string> = { 'Content-Type': 'application/json' };
    propagation.inject(context.active(), headers);

    const payload: ValidateTokenRequest = { accessToken };
    const response = await fetch(`${AUTH_SERVICE_URL}/auth/validate`, {
      method: 'POST',
      headers,
      body: JSON.stringify(payload),
      signal: AbortSignal.timeout(5000),
    });

    const { valid, user }: ValidateTokenResponse = await response.json();
    return valid && user ? user : null;
  } catch (error) {
    console.warn('[Chat API] Failed to check the login token:', error);
    return null;
  }
}

async function answer({ message, history }: ChatRequest, apiKey: string, accessToken: string | undefined, signal: AbortSignal) {
  const user = await getUser(accessToken);
  trace.getActiveSpan()?.setAttribute('user.id', user?.userId ?? 'anonymous');

  const tools = await openTools(user ? accessToken : undefined);
  try {
    const config: GenerateContentConfig = {
      abortSignal: signal,
      systemInstruction: buildSystemPrompt(user),
      ...(tools.declarations.length > 0 && { tools: [{ functionDeclarations: tools.declarations }] }),
    };
    const answerNow: GenerateContentConfig = {
      ...config,
      toolConfig: { functionCallingConfig: { mode: FunctionCallingConfigMode.NONE } },
    };

    const chat = new GoogleGenAI({ apiKey }).chats.create({ model: MODEL, config, history: toContents(history) });
    let response = await chat.sendMessage({ message });

    for (let round = 1; round <= MAX_TOOL_ROUNDS && response.functionCalls; round++) {
      const results = await Promise.all(response.functionCalls.map(async ({ id, name = '', args = {} }) => ({
        functionResponse: { id, name, response: await tools.call(name, args) },
      })));
      response = await chat.sendMessage({ message: results, config: round < MAX_TOOL_ROUNDS ? config : answerNow });
    }

    if (!response.text) {
      throw new Error(`Gemini sent no text (${response.candidates?.[0]?.finishReason ?? 'no candidates'})`);
    }
    return response.text;
  } finally {
    await tools.close();
  }
}

export async function POST(request: NextRequest) {
  const text = await readText(request);
  if (text === null) {
    return NextResponse.json({ error: 'This chat is too long. Please reload the page to start a new one.' }, { status: 413 });
  }

  const body = parseJson(text);
  if (!isChatRequest(body)) {
    return NextResponse.json({ error: `Please send a message of up to ${MAX_MESSAGE_LENGTH} characters.` }, { status: 400 });
  }

  const apiKey = process.env.GEMINI_API_KEY;
  if (!apiKey) {
    console.error('[Chat API] GEMINI_API_KEY is not set');
    return NextResponse.json({ error: 'The assistant is not available right now.' }, { status: 503 });
  }

  return tracer.startActiveSpan('chat.request', async (span) => {
    span.setAttribute('message.length', body.message.length);
    try {
      const accessToken = request.headers.get('authorization')?.replace(/^Bearer /, '');
      const signal = AbortSignal.timeout(ANSWER_TIMEOUT_MS);
      return NextResponse.json({ message: await answer(body, apiKey, accessToken, signal) });
    } catch (error) {
      console.error('[Chat API] Error:', error);
      span.setStatus({ code: SpanStatusCode.ERROR, message: String(error) });
      return NextResponse.json({ error: 'The assistant could not answer. Please try again.' }, { status: 502 });
    } finally {
      span.end();
    }
  });
}
