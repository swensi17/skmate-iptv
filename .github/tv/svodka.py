# One table from all the runs: python3 svodka.py <folder> <apks in order, the judged one last>.
import collections,glob,json,statistics,sys
D,V=sys.argv[1],sys.argv[2].split(','); r=collections.defaultdict(lambda:collections.defaultdict(list)); bad=[]; box=collections.defaultdict(set); runs=collections.defaultdict(set)
for f in sorted(glob.glob(f'{D}/**/num.txt',recursive=True)):
    for l in open(f,encoding='utf8'):
        if l.startswith('R {'): x=json.loads(l[2:]); h=(x['api'],x['state']); box[h].add(x.get('box','?')); runs[h].add(f); r[(x['api'],x['state'],x['what'],x['m'])][x['v']].append((f,x['x']))
        elif 'crash' in l.lower(): bad.append(l.strip()[:200])
G=[('открыто','первый кадр',100),('категории','первый кадр',100),('шаг вниз','первый кадр',100),('панель','первый кадр',100),('каналы открыты','первый кадр',100),('настройки открыты','последний',300),('фильм открыт','последний',300),('возврат','последний',200),('просмотр во время обновления','пауз видео',0)]
last,prev=V[-1],V[-2] if len(V)>1 else None; o=[f'# Приёмка: {" против ".join(V)}','','Медиана (от и до), в скобках после черты число замеров. Эмулятор не равен живой приставке: рисует процессор, поэтому полное время кадра завышено, сравнивать можно только сборки между собой.','']; head=None
for k in sorted(r,key=lambda k:(k[0],k[1],k[2])):
    if head!=k[:2]: head=k[:2]; o+=['',f'## Android API {k[0]}, {k[1]}','',f'Эмулятор: {"; ".join(sorted(box[k[:2]]))}. Прогонов: {len(runs[k[:2]])}.','','| Сценарий | Что | '+' | '.join(V)+' | Цель | Итог |','|'+'---|'*(len(V)+4)]
    s=lambda v:[x for _,x in r[k].get(v,[])]; cell=lambda a:f'{statistics.median(a):g} ({min(a):g}–{max(a):g}/{len(a)})' if a else 'нет'; g=next((n for w,m,n in G if w in k[2] and k[3].startswith(m)),None); a,b=s(last),s(prev) if prev else []
    # Worse or better only when the runs do not overlap at all.
    j=[] if g is None or not a else ['цель есть' if statistics.median(a)<=g else 'цели нет']
    if a and b and not any(w in k[3] for w in ('1 да','кадров за','кругов')) and k[3]!='кадров': j+=['мало замеров' if min(len(a),len(b))<3 else 'хуже' if min(a)>max(b) else 'лучше' if max(a)<min(b) else 'в разбросе']
    if ('удержание' in k[2] or 'пролистывание' in k[2]) and k[3].startswith('главный поток') and a:
        # Drawn without a video card the whole frame says nothing, so holding is judged by the main thread, build against build on one machine.
        w=k[3].startswith('главный поток, худший'); j=[('цель есть' if max(a)<=100 else 'цели нет') if w else ('цель есть' if statistics.median(a)<=5 else 'цели нет')]; g=100 if w else 5
        if prev:
            m=lambda v:{f:statistics.median([x for q,x in r[k][v] if q==f]) for f,_ in r[k].get(v,[])}; x,y=m(last),m(prev); c=sorted(set(x)&set(y)); up=sum(x[f]>y[f] for f in c); dn=sum(x[f]<y[f] for f in c)
            j+=[f'мало прогонов ({len(c)})' if len(c)<3 else f'хуже на всех {len(c)} машинах' if up==len(c) else f'лучше на всех {len(c)} машинах' if dn==len(c) else 'в разбросе']
    o.append(f'| {k[2]} | {k[3]} | '+' | '.join(cell(s(v)) for v in V)+f' | {"до "+str(g) if g is not None else ""} | {", ".join(j)} |')
# Without the first import by the build itself nothing else counts.
MUST=('импорт по ссылке','список после перезапуска','обновление вручную','рамка 1 и свой цвет','рамка 1, цвет обычный')
imp={}
for k in r:
    if 'чистая установка' in k[1] and k[2] in MUST and '1 да' in k[3]: imp.setdefault((k[0],k[1]),{})[k[2]]=[x for _,x in r[k].get(last,[])]
fail=[f'Android API {a}, {b}: {w}' for (a,b),d in imp.items() for w in MUST if not d.get(w) or min(d[w])<1]
o[2:2]=['**Обязательный шаг, чистая установка: '+('не проверен, приёмка не пройдена' if not imp else 'НЕ ПРОШЁЛ ('+'; '.join(fail)+'), приёмка не пройдена' if fail else 'прошёл')+'.**','']
o+=['','Удержание судим по главному потоку. Плавность на живой приставке этим не доказана.','','Падений и зависаний в журналах: '+(str(len(bad)) if bad else 'нет')]+bad[:10]; open('itog.md','w',encoding='utf8').write('\n'.join(o)+'\n'); print('\n'.join(o))
