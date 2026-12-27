# ocr.py: снимок экрана в u.xml, как у uiautomator: он молчит, пока на экране что-то движется
import csv, html, subprocess, sys
png = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout
open('o.png', 'wb').write(png)
tsv = subprocess.run(['tesseract', 'o.png', '-', '-l', 'rus+eng', '--psm', '11', 'tsv'], capture_output=True).stdout.decode('utf8', 'ignore')
lines = {}
for r in csv.DictReader(tsv.splitlines(), delimiter='\t', quoting=csv.QUOTE_NONE):
    if (r.get('text') or '').strip() and float(r['conf']) > 20:
        lines.setdefault((r['block_num'], r['par_num'], r['line_num']), []).append(r)
out = []
for ws in lines.values():
    b = [min(int(w['left']) for w in ws), min(int(w['top']) for w in ws), max(int(w['left']) + int(w['width']) for w in ws), max(int(w['top']) + int(w['height']) for w in ws)]
    out.append('<node text="%s" content-desc="" bounds="[%d,%d][%d,%d]" />' % (html.escape(' '.join(w['text'] for w in ws)), *b))
open('u.xml', 'w', encoding='utf8').write('<h>' + ''.join(out) + '</h>')
