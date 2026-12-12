import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "jsr:@supabase/supabase-js@2";
const corsHeaders = {"Access-Control-Allow-Origin":"*","Access-Control-Allow-Headers":"authorization, apikey, content-type","Access-Control-Allow-Methods":"POST, OPTIONS"};
function response(data: object, status=200) { return new Response(JSON.stringify(data), {status,headers:{...corsHeaders,"Content-Type":"application/json"}}); }
async function sha256(value:string):Promise<string>{const hash=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(value));return Array.from(new Uint8Array(hash)).map(b=>b.toString(16).padStart(2,"0")).join("");}
Deno.serve(async(req:Request)=>{
 if(req.method==="OPTIONS")return new Response("ok",{headers:corsHeaders});
 if(req.method!=="POST")return response({error:"Método no permitido"},405);
 try{
  const body=await req.json(); const deviceId=body.device_id; const deviceKey=body.device_key; const playlistPin=typeof body.playlist_pin==="string"?body.playlist_pin:"";
  if(typeof deviceId!=="string"||!/^\d{4,6}$/.test(deviceId)||typeof deviceKey!=="string"||!/^\d{4,6}$/.test(deviceKey))return response({error:"Device ID y Device KEY deben tener entre 4 y 6 dígitos"},400);
  const supabase=createClient(Deno.env.get("SUPABASE_URL")!,Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!);
  const {data:devices,error:deviceError}=await supabase.from("devices").select("id, owner_id, device_key_hash, active").eq("device_id",deviceId).limit(2);
  if(deviceError||!devices||devices.length!==1||!devices[0].active)return response({error:"Dispositivo no válido o desactivado"},403);
  const device=devices[0]; if(await sha256(deviceKey)!==device.device_key_hash)return response({error:"Device KEY incorrecta"},403);
  const {data:playlists,error:playlistError}=await supabase.from("playlists").select("id, playlist_name, playlist_url, playlist_type, xtream_server, xtream_username, xtream_password, is_default, pin_hash").eq("device_id",device.id).eq("active",true).order("is_default",{ascending:false}).order("created_at",{ascending:true});
  if(playlistError){console.error("Error leyendo listas:",playlistError);return response({error:"No se pudieron leer las listas asignadas"},500);}
  if(!playlists||playlists.length===0)return response({error:"No hay ninguna lista asignada a este dispositivo"},404);
  const {data:settings,error:settingsError}=await supabase.from("app_settings").select("epg_url").eq("owner_id",device.owner_id).maybeSingle();
  if(settingsError)console.error("Error leyendo configuración EPG:",settingsError);
  const primary=playlists.find(p=>p.is_default)||playlists[0];
  const protectedByPin=Boolean(primary.pin_hash);
  if(protectedByPin){
   if(!/^\d{4,8}$/.test(playlistPin))return response({pin_required:true,playlist_name:primary.playlist_name},200);
   if(await sha256(playlistPin)!==primary.pin_hash)return response({error:"PIN incorrecto",pin_required:true},403);
  }
  const normalized=playlists.map(p=>({id:p.id,name:p.playlist_name,type:p.playlist_type||"m3u",url:p.id===primary.id?(p.playlist_url||""):"",server:p.id===primary.id?(p.xtream_server||""):"",username:p.id===primary.id?(p.xtream_username||""):"",password:p.id===primary.id?(p.xtream_password||""):"",is_default:Boolean(p.is_default),pin_protected:Boolean(p.pin_hash)}));
  return response({pin_required:false,pin_protected:protectedByPin,playlists:normalized,playlist_name:primary.playlist_name,playlist_url:primary.playlist_url||"",playlist_type:primary.playlist_type||"m3u",xtream_server:primary.xtream_server||"",xtream_username:primary.xtream_username||"",xtream_password:primary.xtream_password||"",epg_url:settings?.epg_url??""});
 }catch(error){console.error("Error interno:",error);return response({error:"Error interno del servidor"},500);}
});