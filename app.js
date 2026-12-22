import { CreateMLCEngine, prebuiltAppConfig } from "https://esm.run/@mlc-ai/web-llm@0.2.85";
const $=s=>document.querySelector(s);
const SYSTEM_KEY="mila_system_06", MEM_KEY="mila_mem_06", CHAT_KEY="mila_chat_06";
let engine=null, loading=false, busy=false, chat=JSON.parse(localStorage.getItem(CHAT_KEY)||"[]"), memories=JSON.parse(localStorage.getItem(MEM_KEY)||"[]");
let system=localStorage.getItem(SYSTEM_KEY)||$("#personality").value;
function status(t,ok=false){$("#engineStatus span").textContent=t;$("#engineStatus i").style.background=ok?"#78c69a":"#c59b67"}
function bubble(t,w){const d=document.createElement("div");d.className="bubble "+w;$("#messages").append(d);$("#messages").scrollTop=$("#messages").scrollHeight}
chat.forEach(m=>bubble(m.t,m.w));
if(!chat.length)bubble("Olá, Mestre. Sou a Mila. Primeiro vamos carregar o meu motor local. Depois já podemos conversar por texto e ouvir as respostas em voz alta. 💜","mila");
function page(n){document.querySelectorAll(".page").forEach(x=>x.classList.add("hidden"));$("#"+n).classList.remove("hidden");document.querySelectorAll("nav button").forEach(x=>x.classList.toggle("selected",x.dataset.page===n))}
document.querySelectorAll("[data-page]").forEach(x=>x.onclick=()=>page(x.dataset.page));$("#settings").onclick=()=>page("prefs");
let selectedModel="Qwen3.5-0.8B-q4f32_1-MLC";
async function requestAdapter(){
 if(!navigator.gpu)throw new Error("navigator.gpu não está disponível nesta página.");
 let last=null;
 for(const options of [undefined,{powerPreference:"low-power"},{powerPreference:"high-performance"}]){
  try{const a=options?await navigator.gpu.requestAdapter(options):await navigator.gpu.requestAdapter();if(a)return a}
  catch(e){last=e}
 }
 throw new Error("O Chrome anuncia WebGPU, mas não entregou um adaptador à aplicação (requestAdapter devolveu null). "+(last?.message||"Verifica o modo de poupança de energia e actualiza o Chrome."));
}
async function compatibility(){
 $("#check").disabled=true;$("#load").disabled=true;$("#compat").textContent="A verificar WebGPU…";status("A verificar GPU…");
 try{
  const adapter=await requestAdapter();
  const f16=adapter.features?.has("shader-f16");
  selectedModel=f16?"Qwen3.5-0.8B-q4f16_1-MLC":"Qwen3.5-0.8B-q4f32_1-MLC";
  $("#compat").textContent=f16?"WebGPU + shader-f16":"WebGPU básico";
  $("#engineInfo").textContent="Adaptador encontrado. Modelo: "+selectedModel+". A detecção não garante memória suficiente para carregar o modelo.";
  $("#load").disabled=false;status("WebGPU detectado · pronto para tentar");return true;
 }catch(e){$("#compat").textContent="Falha ao detectar GPU";$("#engineInfo").textContent=e.message;status("GPU não disponível");return false}
 finally{$("#check").disabled=false}
}
$("#check").onclick=compatibility;
$("#load").onclick=async()=>{
 if(loading||!await compatibility())return;loading=true;$("#load").disabled=true;$("#check").disabled=true;$("#loadInfo").textContent="A descarregar o modelo. Usa Wi-Fi e mantém esta página aberta.";
 try{
  engine=await CreateMLCEngine(selectedModel,{appConfig:{...prebuiltAppConfig},initProgressCallback:p=>{let pct=Math.round((p.progress||0)*100);$("#bar").style.width=pct+"%";$("#loadInfo").textContent=p.text||("A preparar o modelo: "+pct+"%")}});
  status("Motor local carregado",true);$("#engineInfo").textContent="O motor está pronto. As mensagens são processadas no próprio dispositivo.";$("#loadInfo").textContent="Modelo carregado. Não foi utilizada uma API paga.";
 }catch(e){engine=null;status("Não foi possível iniciar o motor");$("#engineInfo").textContent="O navegador ou dispositivo não conseguiu carregar o modelo. Pode faltar memória gráfica ou compatibilidade.";$("#loadInfo").textContent=String(e?.message||e).slice(0,350);$("#load").disabled=false}
 finally{loading=false;$("#check").disabled=false}
};
function speak(text){if(!$("#speak").checked||!("speechSynthesis"in window))return;speechSynthesis.cancel();const u=new SpeechSynthesisUtterance(text);u.lang="pt-PT";u.rate=.94;u.pitch=1.02;const voices=speechSynthesis.getVoices();const v=voices.find(x=>/^pt-PT$/i.test(x.lang))||voices.find(x=>/^pt/i.test(x.lang));if(v)u.voice=v;speechSynthesis.speak(u)}
$("#stopVoice").onclick=()=>window.speechSynthesis?.cancel();
async function sendMessage(t){
 if(!t||busy)return;busy=true;chat.push({t,w:"user"});bubble(t,"user");localStorage.setItem(CHAT_KEY,JSON.stringify(chat.slice(-60)));
 if(!engine){bubble("Ainda não tenho o motor carregado. Carrega primeiro em «Carregar cérebro», Mestre.","mila");busy=false;return}
 const mem=memories.length?"\nMemórias importantes:\n- "+memories.join("\n- "):"";
 const msgs=[{role:"system",content:system+mem},...chat.slice(-18).map(m=>({role:m.w==="user"?"user":"assistant",content:m.t}))];
 try{const response=await engine.chat.completions.create({messages:msgs,temperature:.75,max_tokens:420});const answer=response.choices?.[0]?.message?.content?.trim()||"Não consegui formular uma resposta.";chat.push({t:answer,w:"mila"});bubble(answer,"mila");localStorage.setItem(CHAT_KEY,JSON.stringify(chat.slice(-60)));speak(answer)}
 catch(e){bubble("Tive um problema ao gerar a resposta: "+String(e.message||e).slice(0,180),"mila")}
 finally{busy=false}
}
$("#send").onsubmit=e=>{e.preventDefault();const t=$("#entry").value.trim();$("#entry").value="";sendMessage(t)};
$("#mic").onclick=()=>{const SR=window.SpeechRecognition||window.webkitSpeechRecognition;if(!SR){$("#voiceHint").textContent="Reconhecimento de voz não disponível neste navegador. Usa o microfone do teclado Android.";return}const r=new SR();r.lang="pt-PT";r.interimResults=false;r.onresult=e=>sendMessage(e.results[0][0].transcript);r.onerror=()=>$("#voiceHint").textContent="Não foi possível captar a voz.";r.start();$("#voiceHint").textContent="A ouvir…"};
$("#remember").onclick=()=>{const t=$("#memoryEntry").value.trim();if(t){memories.push(t);localStorage.setItem(MEM_KEY,JSON.stringify(memories));$("#memoryEntry").value="";renderMem()}};
function renderMem(){const box=$("#memories");box.innerHTML="";if(!memories.length){box.textContent="Ainda sem memórias.";return}memories.forEach((t,i)=>{const d=document.createElement("div");d.className="mem";d.textContent=t+" ";const b=document.createElement("button");b.textContent="Apagar";b.onclick=()=>{memories.splice(i,1);localStorage.setItem(MEM_KEY,JSON.stringify(memories));renderMem()};d.append(b);box.append(d)})}
$("#personality").value=system;$("#savePersonality").onclick=()=>{system=$("#personality").value;localStorage.setItem(SYSTEM_KEY,system);alert("Personalidade guardada.")};
renderMem();compatibility();if("serviceWorker"in navigator)navigator.serviceWorker.register("./sw.js").catch(()=>{});
