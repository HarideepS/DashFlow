const [vertices,ways,restrictions]=network;
const adjacency=vertices.map(()=>[]);
for(const [id,name,direction,refs] of ways){
    for(let i=1;i<refs.length;i++){
        const a=refs[i-1],b=refs[i],cost=distance(vertices[a],vertices[b]);
        if(direction!==-1)adjacency[a].push({to:b,id,name,cost});
        if(direction!==1)adjacency[b].push({to:a,id,name,cost});
    }
}
function nearestVertex(p){
    let best=Infinity,node=-1;
    vertices.forEach((v,i)=>{const d=distance(v,p);if(d<best){best=d;node=i;}});
    return best<100?node:-1;
}
function offlineRoute(start,end){
    const source=nearestVertex(start),dest=nearestVertex(end);
    if(source<0 || dest<0 || source===dest)return null;
    const pending=[{node:source,via:"",cost:0,key:"start"}],visited=new Set(),best=new Map(),parents=new Map();
    while(pending.length){
        pending.sort((a,b)=>b.cost-a.cost);
        const state=pending.pop();
        if(visited.has(state.key))continue;
        visited.add(state.key);
        if(state.node===dest){
            const edges=[];let key=state.key;
            while(parents.has(key)){const [prev,edge]=parents.get(key);edges.push(edge);key=prev;}
            return maneuverSteps(source,edges.reverse());
        }
        for(const edge of adjacency[state.node]){
            const blocked=restrictions.some(([v,from,to,rule])=>v===state.node && from===state.via &&
                (rule.startsWith("only_")?edge.id!==to:edge.id===to));
            if(blocked)continue;
            const key=edge.to+":"+edge.id, cost=state.cost+edge.cost;
            if(cost>=(best.get(key)??Infinity))continue;
            best.set(key,cost);parents.set(key,[state.key,edge]);
            pending.push({node:edge.to,via:edge.id,cost,key});
        }
    }
    return null;
}
function maneuverSteps(source,edges){
    let previous=null,current=vertices[source],street=null;
    const result=[];
    for(const edge of edges){
        const next=vertices[edge.to];
        let angle=0;
        if(previous){
            const bearing=(a,b)=>Math.atan2((b[0]-a[0])*east,(b[1]-a[1])*north)*180/Math.PI;
            angle=(bearing(current,next)-bearing(previous,current)+540)%360-180;
        }
        if(!street || street.road!==edge.name || Math.abs(angle)>40){
            street={road:edge.name,kind:previous?(Math.abs(angle)>25?"turn":"continue"):"depart",
                direction:Math.abs(angle)>25?(angle>0?"right":"left"):"",points:[current]};
            result.push(street);
        }
        street.points.push(next);previous=current;current=next;
    }
    result.push({kind:"arrive",road:"",direction:"",points:[current]});
    return result;
}
