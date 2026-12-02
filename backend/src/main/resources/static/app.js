const $ = s => document.querySelector(s);
const file = $('#file'), preview = $('#preview'), empty = $('#empty'), scan = $('#scan');
let liveTimer = null, statusTimer = null;

function clock(){ $('#clock').textContent = new Intl.DateTimeFormat('vi-VN',{dateStyle:'medium',timeStyle:'medium'}).format(new Date()); }
setInterval(clock,1000); clock();

async function refresh(){
  try{
    const d = await fetch('/api/dashboard').then(r=>r.json());
    $('#total').textContent=d.totalAlerts;
    $('#alerts').innerHTML=d.alerts.length?d.alerts.map(a=>`<div class="alert-row"><span class="tag">${a.type.toUpperCase()}</span><b>${Math.round(a.confidence*100)}% tin cậy</b><span>${a.status}</span><span class="muted">${new Date(a.detectedAt).toLocaleString('vi-VN')}</span></div>`).join(''):'<p class="muted">Chưa có cảnh báo.</p>';
  }catch{ $('#alerts').innerHTML='<p class="muted">Không thể tải dữ liệu backend.</p>'; }
}

function renderResult(d){
  if(!d) return;
  const sorted=[...(d.detections||[])].sort((a,b)=>b.confidence-a.confidence), best=sorted[0];
  $('#model-mode').textContent=`AI: ${(d.modelMode||'yolo').toUpperCase()}`;
  $('#latency').textContent=`${d.processingMs||0} ms`;
  $('#confidence').textContent=best?`${Math.round(best.confidence*100)}%`:'—';
  const danger=sorted.length>0;
  $('#status-card').classList.toggle('danger',danger);
  $('#status-title').textContent=danger?(best.type==='fire'?'PHÁT HIỆN LỬA':'PHÁT HIỆN KHÓI'):'AN TOÀN';
  $('#status-copy').textContent=danger?`${sorted.length} vùng nguy cơ được phát hiện`:'Không phát hiện nguy cơ';
}

function stopLivePolling(){
  if(liveTimer) clearInterval(liveTimer);
  if(statusTimer) clearInterval(statusTimer);
  liveTimer=statusTimer=null;
}

async function detect(selected){
  stopLivePolling();
  preview.src=URL.createObjectURL(selected); preview.style.display='block'; empty.style.display='none'; scan.style.display='block';
  try{
    const response=await fetch('http://localhost:8000/api/detect',{method:'POST',headers:{'Content-Type':selected.type||'application/octet-stream'},body:selected});
    if(!response.ok) throw new Error(await response.text());
    const d=await response.json();
    if(d.detections?.length){
      const saved=await fetch('/api/alerts',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify(d)});
      if(!saved.ok) throw new Error('AI đã nhận diện nhưng backend không lưu được cảnh báo.');
    }
    renderResult(d); await refresh();
  }catch(e){ alert('Không thể nhận diện ảnh.\n'+e.message); }
  finally{scan.style.display='none'}
}

async function startCamera(){
  $('#start-camera').textContent='Đang kết nối...';
  try{
    const started=await fetch('http://localhost:8000/api/stream/start',{method:'POST'});
    if(!started.ok) throw new Error(await started.text());
    preview.style.display='block'; empty.style.display='none';
    const updateFrame=()=>{ preview.src=`http://localhost:8000/api/stream/frame?t=${Date.now()}`; };
    updateFrame(); liveTimer=setInterval(updateFrame,500);
    const updateStatus=async()=>{
      const s=await fetch('http://localhost:8000/api/stream/status').then(r=>r.json());
      renderResult(s.latest);
    };
    await updateStatus(); statusTimer=setInterval(updateStatus,1500);
  }catch(e){
    $('#start-camera').textContent='Bật camera';
    alert('Không thể mở camera.\n'+e.message);
  }
}

file.addEventListener('change',e=>e.target.files[0]&&detect(e.target.files[0]));
$('#refresh').addEventListener('click',refresh);
$('#start-camera').addEventListener('click',startCamera);
['dragenter','dragover'].forEach(x=>$('#dropzone').addEventListener(x,e=>{e.preventDefault();e.currentTarget.classList.add('drag')}));
['dragleave','drop'].forEach(x=>$('#dropzone').addEventListener(x,e=>{e.preventDefault();e.currentTarget.classList.remove('drag')}));
$('#dropzone').addEventListener('drop',e=>e.dataTransfer.files[0]&&detect(e.dataTransfer.files[0]));
refresh(); setInterval(refresh,5000);
