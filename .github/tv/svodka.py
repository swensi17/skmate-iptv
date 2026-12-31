# One table from all the runs: python3 svodka.py <folder> <apks in order, the judged one last>.
import collections,glob,json,statistics,sys
D,V=sys.argv[1],sys.argv[2].split(','); r=collections.defaultdict(lambda:collections.defaultdict(list)); bad=[]; box=collections.defaultdict(set); runs=collections.defaultdict(set)
for f in sorted(glob.glob(f'{D}/**/num.txt',recursive=True)):
    for l in open(f,encoding='utf8'):
        if l.startswith('R {'): x=json.loads(l[2:]); h=(x['api'],x['state']); box[h].add(x.get('box','?')); runs[h].add(f); r[(x['api'],x['state'],x['what'],x['m'])][x['v']].append((x['round'],x['x']))
        elif 'crash' in l.lower(): bad.append(l.strip()[:200])
G=[('открыто','первый кадр',100),('категории','первый кадр',100),('шаг вниз','первый кадр',100),('панель','первый кадр',100),('пролистывание','самый долгий',100),('пролистывание','кадров дольше 32',5),('каналы открыты','первый кадр',100),('удержание','самый долгий',100),('удержание','кадров дольше 32',5),('настройки открыты','последний',300),('фильм открыт','последний',300),('возврат','последний',200),('просмотр во время обновления','пауз видео',0)]
last,prev=V[-1],V[-2] if len(V)>1 else None; o=[f'# Приёмка: {" против ".join(V)}','','Медиана (от и до), в скобках после черты число замеров. Эмулятор не равен живой приставке: рисует процессор, поэтому полное время кадра завышено, сравнивать можно только сборки между собой.','']; head=None
for k in sorted(r,key=lambda k:(k[0],k[1],k[2])):
    if head!=k[:2]: head=k[:2]; o+=['',f'## Android API {k[0]}, {k[1]}','',f'Эмулятор: {"; ".join(sorted(box[k[:2]]))}. Прогонов: {len(runs[k[:2]])}.','','| Сценарий | Что | '+' | '.join(V)+' | Цель | Итог |','|'+'---|'*(len(V)+4)]
    s=lambda v:[x for _,x in r[k].get(v,[])]; cell=lambda a:f'{statistics.median(a):g} ({min(a):g}–{max(a):g}/{len(a)})' if a else 'нет'; g=next((n for w,m,n in G if w in k[2] and k[3].startswith(m)),None); a,b=s(last),s(prev) if prev else []
    # Worse or better only when the runs do not overlap at all.
    j=[] if g is None or not a else ['цель есть' if statistics.median(a)<=g else 'цели нет']
    if a and b and not any(w in k[3] for w in ('1 да','кадров за','кругов')) and k[3]!='кадров': j+=['мало замеров' if min(len(a),len(b))<3 else 'хуже' if min(a)>max(b) else 'лучше' if max(a)<min(b) else 'в разбросе']
    o.append(f'| {k[2]} | {k[3]} | '+' | '.join(cell(s(v)) for v in V)+f' | {"до "+str(g) if g is not None else ""} | {", ".join(j)} |')
o+=['','Падений и зависаний в журналах: '+(str(len(bad)) if bad else 'нет')]+bad[:10]; open('itog.md','w',encoding='utf8').write('\n'.join(o)+'\n'); print('\n'.join(o))
