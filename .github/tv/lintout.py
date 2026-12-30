import glob,xml.etree.ElementTree as E
for p in glob.glob('**/build/reports/lint-results-*.xml',recursive=True):
    print('##',p)
    for i in E.parse(p).getroot():
        if i.get('severity') in ('Error','Fatal') or i.get('id') in ('NewApi','InlinedApi','ObsoleteSdkInt') and i.get('id')!='ObsoleteSdkInt':
            l=i.find('location'); print(i.get('severity'),i.get('id'),l.get('file').split('/skmate-iptv/')[-1],l.get('line'),'|',i.get('message')[:170])
