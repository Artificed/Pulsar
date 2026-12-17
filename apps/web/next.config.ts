import type { NextConfig } from "next";

const isDevelopment = process.env.NODE_ENV === "development";

const otherOrigins = [
  process.env.NEXT_PUBLIC_AUTH_SERVICE_URL,
  process.env.NEXT_PUBLIC_EVENT_SERVICE_URL,
  process.env.NEXT_PUBLIC_BOOKING_SERVICE_URL,
  process.env.NEXT_PUBLIC_OTEL_COLLECTOR_URL || "http://localhost:4318",
]
  .filter((url) => url?.startsWith("http"))
  .map((url) => new URL(url!).origin);

const contentSecurityPolicy = [
  "default-src 'self'",
  ["script-src 'self' 'unsafe-inline'", ...(isDevelopment ? ["'unsafe-eval'"] : [])].join(" "),
  "style-src 'self' 'unsafe-inline'",
  "img-src 'self' https: data:",
  ["connect-src 'self'", ...new Set(otherOrigins), ...(isDevelopment ? ["ws:"] : [])].join(" "),
  "object-src 'none'",
  "base-uri 'self'",
  "form-action 'self'",
  "frame-ancestors 'none'",
].join("; ");

const nextConfig: NextConfig = {
  output: "standalone",
  poweredByHeader: false,
  headers: async () => [
    {
      source: "/:path*",
      headers: [
        { key: "Content-Security-Policy", value: contentSecurityPolicy },
        { key: "Permissions-Policy", value: "camera=(), geolocation=(), microphone=()" },
        { key: "Referrer-Policy", value: "strict-origin-when-cross-origin" },
        { key: "Strict-Transport-Security", value: "max-age=31536000" },
        { key: "X-Content-Type-Options", value: "nosniff" },
        { key: "X-Frame-Options", value: "DENY" },
      ],
    },
  ],
};

export default nextConfig;
