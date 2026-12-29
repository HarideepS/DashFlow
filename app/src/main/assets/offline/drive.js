const canvas = document.querySelector("canvas");
const ctx = canvas.getContext("2d");
const instruction = document.querySelector("#instruction");
const statusText = document.querySelector("#status");
const segments = [];
const turns = [];
const east = typeof savedArea==="undefined" ? 106200 : 111320*Math.cos(savedArea[1]*Math.PI/180), north = 110700;
let length = 0, progress = 0, mode = "overview", timer, fix, message = "";
function distance(a,b) { return Math.hypot((a[0]-b[0])*east,(a[1]-b[1])*north); }
let points,mid,span,unproject,picking=false,lastFix=null;
function loadRoute(itinerary) {
length=0;progress=0;segments.length=0;turns.length=0;
for (const step of itinerary) {
    turns.push({at:length, step});
    for (let i=1;i<step.points.length;i++) {
        const a=step.points[i-1], b=step.points[i], meters=distance(a,b);
        if (meters>0) { segments.push({a,b,at:length,meters}); length+=meters; }
    }
}
points = segments.map(s=>s.a).concat([segments[segments.length-1].b]);
mid = [0,1].map(i=>(Math.min(...points.map(p=>p[i]))+Math.max(...points.map(p=>p[i])))/2);
span = [0,1].map(i=>2*Math.max(...points.map(p=>Math.abs(p[i]-mid[i]))));
}
loadRoute(steps);
if(typeof savedArea!=="undefined"){
    mid=savedArea.slice(0,2);span=savedArea.slice(2,4);
    document.querySelector("header small").textContent=savedArea[4]+" · OFFLINE";
    message="Choose Set end to route in this area";
}
function draw() {
    const w=canvas.clientWidth,h=canvas.clientHeight;
    if (!w || !h) return;
    const ratio=Math.min(window.devicePixelRatio,2);
    canvas.width=w*ratio; canvas.height=h*ratio; ctx.scale(ratio,ratio);
    const scale=Math.min(w*0.86/(span[0]*east),h*0.83/(span[1]*north));
    unproject=(x,y)=>[mid[0]+(x-w/2)/(east*scale),mid[1]-(y-h/2)/(north*scale)];
    const xy=p=>[w/2+(p[0]-mid[0])*east*scale,h/2-(p[1]-mid[1])*north*scale];
    function line(coords,color,width) {
        ctx.beginPath(); coords.forEach((p,i)=>{const [x,y]=xy(p); if(i)ctx.lineTo(x,y);else ctx.moveTo(x,y);});
        ctx.strokeStyle=color;ctx.lineWidth=width;ctx.stroke();
    }
    for(const [kind,coords] of roads) line(coords,"#385062",/primary|trunk/.test(kind)?3:1.25);
    line(points,"#53dfbd",4);
    const seg=segments.find(s=>progress<=s.at+s.meters)||segments[segments.length-1];
    const t=Math.min(1,Math.max(0,(progress-seg.at)/seg.meters));
    const pos=mode==="gps"?fix:[seg.a[0]+t*(seg.b[0]-seg.a[0]),seg.a[1]+t*(seg.b[1]-seg.a[1])];
    function dot(p,color,r) { const [x,y]=xy(p);ctx.beginPath();ctx.arc(x,y,r,0,Math.PI*2);ctx.fillStyle=color;ctx.fill();ctx.strokeStyle="white";ctx.lineWidth=2;ctx.stroke(); }
    dot(points[points.length-1],"#faaf65",6); if(pos)dot(pos,"#258bff",6);
    const next=turns.slice(1).find(m=>m.at>progress+3);
    const maneuver=next && next.step;
    const action=maneuver && (maneuver.kind==="arrive"?"Arrive at destination":[maneuver.kind,maneuver.direction].filter(Boolean).join(" "));
    instruction.textContent=message || (next ? Math.round(next.at-progress)+" m · "+action+(maneuver.road?" · "+maneuver.road:""):"Arrived at destination");
    statusText.textContent=mode==="gps"?"GPS":mode==="preview"?"Preview":"Offline";
}
function stopPreview() { clearInterval(timer); }
document.querySelector("#preview").onclick=()=>{
    stopPreview(); progress=0;mode="preview";message="";draw();
    timer=setInterval(()=>{progress=Math.min(length,progress+8);draw();if(progress===length)stopPreview();},400);
};
document.querySelector("#live").onclick=()=>{stopPreview();mode="gps";fix=null;message="Waiting for GPS in the saved area";draw();};
window.gpsFix=(lat,lon)=>{
    lastFix=[lon,lat];
    if(mode!=="gps")return;
    fix=[lon,lat];let best=Infinity,along=0;
    for(const s of segments){
        const dx=(s.b[0]-s.a[0])*east,dy=(s.b[1]-s.a[1])*north;
        const t=Math.max(0,Math.min(1,((lon-s.a[0])*east*dx+(lat-s.a[1])*north*dy)/(s.meters*s.meters)));
        const d=distance(fix,[s.a[0]+t*(s.b[0]-s.a[0]),s.a[1]+t*(s.b[1]-s.a[1])]);
        if(d<best){best=d;along=s.at+t*s.meters;}
    }
    message=best>60?"Outside the saved route":"";
    if(!message)progress=along;
    draw();
};
window.gpsLost=()=>{lastFix=null;if(mode==="gps"){fix=null;message="Waiting for a fresh GPS fix";draw();}};
window.addEventListener("resize",draw);draw();

let pickedStart=null, choosingStart=false;
document.querySelector("#pick").onclick=()=>{
    stopPreview();mode="overview";picking=true;pickedStart=null;
    choosingStart=typeof savedArea!=="undefined" && !(lastFix && nearestVertex(lastFix)>=0);
    message=choosingStart?"Tap your starting road":"Tap a road for your destination";draw();
};
canvas.onclick=event=>{
    if(!picking || !unproject)return;
    const rect=canvas.getBoundingClientRect();
    const end=unproject(event.clientX-rect.left,event.clientY-rect.top);
    if(choosingStart){
        if(nearestVertex(end)<0){message="Tap closer to a mapped road";draw();return;}
        pickedStart=end;choosingStart=false;message="Tap your destination road";draw();return;
    }
    const start=pickedStart || (lastFix && nearestVertex(lastFix)>=0?lastFix:steps[0].points[0]);
    const route=offlineRoute(start,end);
    if(!route){message="No connected route here · tap another road";draw();return;}
    picking=false;loadRoute(route);message="";draw();
};

window.pauseDrive=()=>{stopPreview();window.gpsLost();};
let panStart;
canvas.style.touchAction="none";
canvas.onpointerdown=e=>{
    if(picking)return;
    panStart={x:e.clientX,y:e.clientY,center:mid.slice()};
    canvas.setPointerCapture(e.pointerId);
};
canvas.onpointermove=e=>{
    if(!panStart || !unproject)return;
    const a=unproject(panStart.x,panStart.y),b=unproject(e.clientX,e.clientY);
    mid=[panStart.center[0]+a[0]-b[0],panStart.center[1]+a[1]-b[1]];draw();
};
canvas.onpointerup=canvas.onpointercancel=()=>{panStart=null;};
