import { writeFileSync } from "node:fs"; import { gzipSync } from "node:zlib";
const P=9777; let s=7; const R=()=>(s=(s*1103515245+12345)&0x7fffffff)/0x7fffffff; const pick=a=>a[Math.floor(R()*a.length)];
const W="новости фильм сериал спорт футбол хоккей кино драма комедия любовь город история природа вечер утро страна жизнь дорога время герой тайна вокруг света документальный программа ведущий гости студии расскажут самые интересные события недели последние выпуск сезон серия детектив море путешествие музыка концерт звезда победа матч чемпионат".split(" ");
const words=n=>{let o=[];for(let i=0;i<n;i++)o.push(pick(W));return o.join(" ")};
const N1=["Первый","Россия","Матч","НТВ","СТС","Кино","Детский","Discovery","Viasat","Fox","Eurosport","Sky","Канал","Премьера","Наука","Охота","Музыка","News","Планета","Дом"];
function make(name,nCh,nGroups,nIds,past,ahead,descW,perDay,arch){
  let m=`#EXTM3U url-tvg="http://localhost:${P}/${name}.xml.gz"\n`;
  const ids=[...Array(nIds)].map((_,i)=>`ch-${i}`), names=ids.map((_,i)=>`${pick(N1)} ${pick(N1)} ${i}`);
  for(let i=0;i<nCh;i++){const k=i%nIds,v=["",""," HD"," FHD"," +2"," UHD"," orig"][Math.floor(i/nIds)%7];
    m+=`#EXTINF:-1 tvg-id="${ids[k]}" tvg-name="${names[k]}" tvg-logo="http://localhost:${P}/logo/${i%7===3?"bad":"l"}${k}.svg" group-title="Группа ${i%nGroups} ${W[i%nGroups%W.length]}"${arch?` catchup="shift" catchup-days="7" timeshift="7"`:""},${names[k]}${v}\nhttp://localhost:${P}/s/${i}/${"x".repeat(arch?90:10)}/index.m3u8?token=${"abcdef0123456789".repeat(arch?6:1)}${i}\n`;}
  writeFileSync(`data/${name}.m3u`,m);
  const now=Date.now(),H=3600e3,out=["<?xml version=\"1.0\" encoding=\"UTF-8\"?><tv>\n"];
  ids.forEach((id,i)=>out.push(`<channel id="${id}"><display-name lang="ru">${names[i]}</display-name><display-name>${names[i]} HD</display-name><icon src="http://localhost:${P}/logo/l${i}.svg"/></channel>\n`));
  const T=t=>new Date(t).toISOString().replace(/[-:T]/g,"").slice(0,14)+" +0000"; let n=0;
  const step=24*H/perDay, t0=Math.floor((now-past*24*H)/H)*H;
  const pool=[...Array(3000)].map(()=>words(descW)), tp=[...Array(3000)].map(()=>words(3));
  const bufs=[];
  for(let i=0;i<nIds;i++){for(let t=t0;t<now+ahead*24*H;t+=step){n++;out.push(`<programme start="${T(t)}" stop="${T(t+step)}" channel="${ids[i]}"><title lang="ru">${pick(tp)}</title>${descW?`<desc lang="ru">${pick(pool)}</desc>`:""}<category lang="ru">кино</category></programme>\n`);}
    if(i%100===0){bufs.push(Buffer.from(out.join("")));out.length=0;}}
  out.push("</tv>"); bufs.push(Buffer.from(out.join(""))); const all=Buffer.concat(bufs);
  const gz=gzipSync(all,{level:4}); writeFileSync(`data/${name}.xml.gz`,gz); console.log(name,"m3u",m.length,"programmes",n,"xml",all.length,"gz",gz.length);
}

make("big",10000,120,1500,1,1,8,28,true);
