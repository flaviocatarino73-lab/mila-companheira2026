import { CreateMLCEngine, prebuiltAppConfig } from "https://esm.run/@mlc-ai/web-llm@0.2.89";
const $=s=>document.querySelector(s);
const SYSTEM_KEY="mila_system_06", MEM_KEY="mila_mem_06", CHAT_KEY="mila_chat_06";
let engine=null,loading=false,busy=false,chat=JSON.parse(localStorage.getItem(CHAT_KEY)||"[]"),memories=JSON.parse(localStorage.getItem(MEM_KEY)||"[]");
let system=localStorage.getItem(SYSTEM_KEY)||$("#personality").value;
function status(t,ok=false){$("#engineStatus span").textContent=t;$("#engineStatus i").style.background=ok?"#78c69a":"#c59b67"}
function bubble(t,w){const d=document.createElement("div");d.className="bubble "+w;d.textContent=t;$("#messages").append(d);$("#messages").scrollTop=$("#messages").scrollHeight}
chat.forEach(m=>bubble(m.t,m.w));
if(!chat.length)bubble("Olá, Mestre. Sou a Mila. Primeiro vamos carregar o meu motor local. Depois já podemos conversar por texto e ouvir as respostas em voz alta. 💜","mila");
function page(n){document.querySelectorAll(".page").forEach(x=>x.classList.add("hidden"));$("#"+n).classList.remove("hidden");document.querySelectorAll("nav button").forEach(x=>x.classList.toggle("selected",x.dataset.page===n))}
document.querySelectorAll("[data-page]").forEach(x=>x.onclick=()=>page(x.dataset.page));$("#settings").onclick=()=>page("prefs");
let selectedModel="Qwen3.5-0.8B-q4f32_1-MLC";
async function requestAdapter(){
 if(!navigator.gpu)throw new Error("DIAG 08: navigator.gpu não existe nesta página.");
 let last=null;
 for(const options of [undefined,{powerPreference:"low-power"},{powerPreference:"high-performance"}]){
  try{const a=options?await navigator.gpu.requestAdapter(options):await navigator.gpu.requestAdapter();if(a)return a}
  catch(e){last=e}
 }
 throw new Error("DIAG 08: navigator.gpu existe, mas requestAdapter() não entregou adaptador. "+(last?.name||"")+" "+(last?.message||"Sem mensagem do navegador."));
}
async function compatibility(){
 $("#check").disabled=true;$("#load").disabled=true;$("#compat").textContent="Diagnóstico WebGPU 08…";status("A verificar GPU…");
 try{
  const adapter=await requestAdapter(),f16=adapter.features?.has("shader-f16");
  selectedModel=f16?"Qwen3.5-0.8B-q4f16_1-MLC":"Qwen3.5-0.8B-q4f32_1-MLC";
  $("#compat").textContent="DIAG 08 · adaptador encontrado";
  $("#engineInfo").textContent="WebGPU confirmado. Modelo: "+selectedModel+". A detecção não garante memória suficiente para carregar o modelo.";
  $("#load").disabled=false;status("WebGPU detectado · pronto para tentar");return true;
 }catch(e){$("#compat").textContent="Diagnóstico WebGPU 08 falhou";$("#engineInfo").textContent=e.message;status("GPU não disponível");return false}
 finally{$("#check").disabled=false}
}
$("#check").onclick=compatibility;
$("#load").onclick=async()=>{
 if(loading||!await compatibility())return;loading=true;$("#load").disabled=true;$("#check").disabled=true;$("#loadInfo").textContent="A descarregar o modelo. Usa Wi-Fi e mantém esta página aberta.";
 try{engine=await CreateMLCEngine(selectedModel,{appConfig:{...prebuiltAppConfig},initProgressCallback:p=>{let pct=Math.round((p.progress||0)*100);$("#bar").style.width=pct+"%";$("#loadInfo").textContent=p.text||("A preparar o modelo: "+pct+"%")}});
 status("Motor local carregado",true);$("#engineInfo").textContent="O motor está pronto. As mensagens são processadas no próprio dispositivo.";$("#loadInfo").textContent="Modelo carregado. Não foi utilizada uma API paga."}
 catch(e){engine=null;status("Não foi possível iniciar o motor");$("#engineInfo").textContent="O navegador ou dispositivo não conseguiu carregar o modelo.";$("#loadInfo").textContent=String(e?.message||e).slice(0,350);$("#load").disabled=false}
 finally{loading=false;$("#check").disabled=false}
};
let speechQueue=[],speaking=false;
function queueSpeech(text){
 if(!$("#speak").checked||!("speechSynthesis"in window))return;
 speechQueue.push(text);
 if(!speaking)playSpeechQueue();
}
function playSpeechQueue(){
 if(!speechQueue.length){speaking=false;return}
 speaking=true;
 const text=speechQueue.shift();
 const u=new SpeechSynthesisUtterance(text);
 const voices=speechSynthesis.getVoices();
 const v=voices.find(x=>/^pt-PT$/i.test(x.lang))||voices.find(x=>/^pt/i.test(x.lang));
 u.lang="pt-PT";u.rate=1.04;u.pitch=1.04;if(v)u.voice=v;
 u.onend=playSpeechQueue;u.onerror=playSpeechQueue;
 speechSynthesis.resume();speechSynthesis.speak(u);
}
function stopSpeech(){speechQueue=[];speaking=false;window.speechSynthesis?.cancel()}
$("#stopVoice").onclick=stopSpeech;
async function sendMessage(t){
 if(!t||busy)return;busy=true;chat.push({t,w:"user"});bubble(t,"user");localStorage.setItem(CHAT_KEY,JSON.stringify(chat.slice(-60)));
 if(!engine){bubble("Ainda não tenho o motor carregado. Carrega primeiro em «Carregar cérebro», Mestre.","mila");busy=false;return}
 const mem=memories.length?"\nMemórias importantes:\n- "+memories.join("\n- "):"";
 const styleGuard="\\n\\nREGRAS DE CONVERSA: Responde em português europeu natural. Sê espontânea e específica. Não repitas saudações, frases feitas, explicações ou a mesma estrutura de respostas anteriores. Evita começar sempre por Mestre. Responde normalmente em 1 a 3 frases, sem te apresentares nem repetires que és uma assistente. Usa o contexto recente e acrescenta informação nova. Se não souberes, diz isso claramente.";
 const msgs=[{role:"system",content:system+mem+styleGuard},...chat.slice(-6).map(m=>({role:m.w==="user"?"user":"assistant",content:m.t}))];
 try{
  const node=document.createElement("div");node.className="bubble mila";node.textContent="";$("#messages").append(node);
  let answer="",pendingSpeech="";
  const stream=await engine.chat.completions.create({messages:msgs,temperature:.7,max_tokens:180,stream:true});
  for await (const part of stream){
   const piece=part.choices?.[0]?.delta?.content||"";
   if(!piece)continue;
   answer+=piece;node.textContent=answer;$("#messages").scrollTop=$("#messages").scrollHeight;
   pendingSpeech+=piece;
   const match=pendingSpeech.match(/^([\\s\\S]*?[.!?])(?:\\s|$)/);
   if(match){queueSpeech(match[1].trim());pendingSpeech=pendingSpeech.slice(match[0].length).trimStart()}
  }
  if(pendingSpeech.trim())queueSpeech(pendingSpeech.trim());
  answer=answer.trim()||"Não consegui formular uma resposta.";
  node.textContent=answer;chat.push({t:answer,w:"mila"});localStorage.setItem(CHAT_KEY,JSON.stringify(chat.slice(-60)));
 }
 catch(e){bubble("Tive um problema ao gerar a resposta: "+String(e.message||e).slice(0,180),"mila")}
 finally{busy=false}
}
$("#send").onsubmit=e=>{e.preventDefault();const t=$("#entry").value.trim();$("#entry").value="";sendMessage(t)};
$("#mic").onclick=()=>{const SR=window.SpeechRecognition||window.webkitSpeechRecognition;if(!SR){$("#voiceHint").textContent="Reconhecimento de voz não disponível neste navegador. Usa o microfone do teclado Android.";return}const r=new SR();r.lang="pt-PT";r.interimResults=false;r.onresult=e=>sendMessage(e.results[0][0].transcript);r.onerror=()=>$("#voiceHint").textContent="Não foi possível captar a voz.";r.start();$("#voiceHint").textContent="A ouvir…"};
$("#remember").onclick=()=>{const t=$("#memoryEntry").value.trim();if(t){memories.push(t);localStorage.setItem(MEM_KEY,JSON.stringify(memories));$("#memoryEntry").value="";renderMem()}};
function renderMem(){const box=$("#memories");box.innerHTML="";if(!memories.length){box.textContent="Ainda sem memórias.";return}memories.forEach((t,i)=>{const d=document.createElement("div");d.className="mem";d.textContent=t+" ";const b=document.createElement("button");b.textContent="Apagar";b.onclick=()=>{memories.splice(i,1);localStorage.setItem(MEM_KEY,JSON.stringify(memories));renderMem()};d.append(b);box.append(d)})}
$("#personality").value=system;$("#savePersonality").onclick=()=>{system=$("#personality").value;localStorage.setItem(SYSTEM_KEY,system);alert("Personalidade guardada.")};
renderMem();compatibility();if("serviceWorker"in navigator)navigator.serviceWorker.register("./sw.js").catch(()=>{});
