import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";

const allowedOrigin = "https://ceballos1984.github.io";
const corsHeaders = {
  "Access-Control-Allow-Origin": allowedOrigin,
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Vary": "Origin"
};

function response(data: object, status = 200) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" }
  });
}

function constantTimeEqual(a: string, b: string): boolean {
  if (a.length !== b.length) return false;
  let diff = 0;
  for (let i = 0; i < a.length; i++) diff |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return diff === 0;
}

// Best-effort per-instance throttling; use Supabase/WAF rate limits for a durable global limit.
const attempts = new Map<string, { count: number; resetAt: number }>();

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return response({ error: "Método no permitido" }, 405);
  if (req.headers.get("origin") !== allowedOrigin) return response({ error: "Origen no permitido" }, 403);

  const ip = req.headers.get("x-forwarded-for")?.split(",")[0]?.trim() || "unknown";
  const now = Date.now();
  const entry = attempts.get(ip);
  if (entry && entry.resetAt > now && entry.count >= 8) {
    return response({ error: "Demasiados intentos. Espera unos minutos." }, 429);
  }
  if (!entry || entry.resetAt <= now) attempts.set(ip, { count: 1, resetAt: now + 15 * 60 * 1000 });
  else entry.count++;

  try {
    const body = await req.json();
    const username = Deno.env.get("PORTAL_USERNAME") || "";
    const password = Deno.env.get("PORTAL_PASSWORD") || "";
    const email = Deno.env.get("PORTAL_AUTH_EMAIL") || "";

    if (!username || !password || !email) {
      console.error("Faltan secretos de configuración de portal-login.");
      return response({ error: "Acceso no configurado todavía." }, 503);
    }

    const suppliedUser = typeof body.username === "string" ? body.username : "";
    const suppliedPassword = typeof body.password === "string" ? body.password : "";
    if (!constantTimeEqual(suppliedUser, username) || !constantTimeEqual(suppliedPassword, password)) {
      return response({ error: "Usuario o contraseña incorrectos." }, 401);
    }

    const supabase = createClient(
      Deno.env.get("SUPABASE_URL")!,
      Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!
    );
    const { data, error } = await supabase.auth.admin.generateLink({
      type: "magiclink",
      email
    });
    const tokenHash = data?.properties?.hashed_token;
    if (error || !tokenHash) {
      console.error("No se pudo crear la sesión del portal:", error?.message || "sin token");
      return response({ error: "No se pudo iniciar sesión. Inténtalo más tarde." }, 500);
    }

    attempts.delete(ip);
    return response({ token_hash: tokenHash, type: "magiclink" });
  } catch (error) {
    console.error("Error en portal-login:", error);
    return response({ error: "Solicitud no válida." }, 400);
  }
});
