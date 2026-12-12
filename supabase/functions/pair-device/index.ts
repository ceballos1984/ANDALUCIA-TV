import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";
const cors={"Access-Control-Allow-Origin":"*","Access-Control-Allow-Headers":"authorization, apikey, content-type, x-client-info","Access-Control-Allow-Methods":"POST, OPTIONS"};
const out=(data:object,status=200)=>new Response(JSON.stringify(data),{status,headers:{...cors,"Content-Type":"application/json"}});
async function hash(v:string){const b=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(v));return Array.from(new Uint8Array(b)).map(x=>x.toString(16).padStart(2,"0")).join("");}
async function stableKey(androidHash:string,secret:string){const k=await crypto.subtle.importKey("raw",new TextEncoder().encode(secret),{name:"HMAC",hash:"SHA-256"},false,["sign"]);const sig=new Uint8Array(await crypto.subtle.sign("HMAC",k,new TextEncoder().encode(androidHash)));const n=((sig[0]<<24)|(sig[1]<<16)|(sig[2]<<8)|sig[3])>>>0;return String(100000+n%900000);}
Deno.serve(async(req)=>{
 if(req.method==="OPTIONS")return new Response("ok",{headers:cors});
 if(req.method!=="POST")return out({error:"Método no permitido"},405);
 try{
  const auth=req.headers.get("Authorization")||"";
  if(!auth.startsWith("Bearer "))return out({error:"Inicia sesión en el portal"},401);
  const url=Deno.env.get("SUPABASE_URL")!,key=Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
  const admin=createClient(url,key);
  const token=auth.slice(7);
  const {data:userData,error:userError}=await admin.auth.getUser(token);
  if(userError||!userData.user)return out({error:"Sesión no válida"},401);
  const body=await req.json();
  const rowId=String(body.device_row_id||"");
  const code=String(body.pairing_code||"");
  if(!/^[0-9a-f-]{36}$/i.test(rowId)||!/^\d{6}$/.test(code))return out({error:"Selecciona un dispositivo e introduce el código de vinculación"},400);
  const {data:device,error:deviceError}=await admin.from("devices").select("id,owner_id,active,device_id").eq("id",rowId).maybeSingle();
  if(deviceError||!device||device.owner_id!==userData.user.id)return out({error:"Dispositivo no encontrado en tu cuenta"},404);
  if(!device.active)return out({error:"El dispositivo está bloqueado"},403);
  const {data:request,error:reqError}=await admin.from("device_pairing_requests").select("id,android_id_hash,expires_at").eq("pairing_code_hash",await hash(code)).gt("expires_at",new Date().toISOString()).maybeSingle();
  if(reqError||!request)return out({error:"Código incorrecto o caducado. Genera uno nuevo desde la aplicación."},404);
  const {data:existing}=await admin.from("devices").select("id").eq("android_id_hash",request.android_id_hash).maybeSingle();
  if(existing&&existing.id!==device.id)return out({error:"Este dispositivo ya está vinculado a otra cuenta"},409);
  const stable=await stableKey(request.android_id_hash,key);
  const {error:updateError}=await admin.from("devices").update({android_id_hash:request.android_id_hash,device_key_hash:await hash(stable)}).eq("id",device.id);
  if(updateError)return out({error:"No se pudo vincular el dispositivo"},500);
  await admin.from("device_pairing_requests").delete().eq("id",request.id);
  return out({success:true,message:"Dispositivo vinculado. Pulsa RECARGAR PORTAL en la aplicación."});
 }catch(e){console.error(e);return out({error:"Error interno"},500);}
});
