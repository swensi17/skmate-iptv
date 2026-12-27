"""Витрина для снимков в README: demo.py <адрес сервера без /> <папка> [часовой пояс, часы]
Кладёт в папку pl.m3u, epg.xml, logo/*.png. Видео: /live/<n>.ts отдаёт свой сервер (sintel, см. zadacha.md).
Каналы и передачи выдуманы, чужих знаков нет."""
import sys, os, time
from xml.sax.saxutils import escape as e
from PIL import Image, ImageDraw, ImageFont
B, out = sys.argv[1].rstrip('/'), sys.argv[2]; os.makedirs(out + '/logo', exist_ok=True)
C = [  # имя, группа, буквы, цвет, передачи по кругу
 ("Горизонт HD", "Кино", "Г", "#2F6FED", ["Дорога к северу", "Последний маяк", "Город у воды", "Письма из экспедиции"]),
 ("Кинозал", "Кино", "КЗ", "#C2372E", ["Синтел", "Зимний перевал", "Два билета до моря", "Тихая гавань"]),
 ("Премьера", "Кино", "П", "#8A5A14", ["Старый фотограф", "Поезд в пять утра", "Синтел", "Дом на холме"]),
 ("Планета", "Познавательные", "ПЛ", "#1E8E5A", ["Жизнь тундры", "Острова Тихого океана", "Как растёт лес", "Подводные горы"]),
 ("Наука сегодня", "Познавательные", "Н", "#0F7C8C", ["Из чего сделан лёд", "Телескопы", "Мосты и тоннели", "Погода изнутри"]),
 ("История", "Познавательные", "И", "#7A4B2A", ["Морские пути", "Старые карты", "Ремёсла", "Крепости севера"]),
 ("Арена Спорт", "Спорт", "АС", "#D9480F", ["Футбол. Обзор тура", "Хоккей. Прямой эфир", "Лыжные гонки", "Студия"]),
 ("Старт HD", "Спорт", "С", "#1864AB", ["Биатлон. Эстафета", "Теннис", "Плавание. Финалы", "Дневник"]),
 ("Мультик", "Детские", "М", "#E08A00", ["Лесная школа", "Кот и облака", "Сказки на ночь", "Маленький механик"]),
 ("Почемучка", "Детские", "?", "#5C940D", ["Почему небо синее", "Рисуем вместе", "Весёлая азбука", "Опыты на кухне"]),
 ("Музыка 24", "Музыка", "24", "#B02A5B", ["Утренний эфир", "Живой концерт", "Джаз", "Новые записи"]),
 ("Вкус", "Хобби", "В", "#A23B1C", ["Домашний хлеб", "Рынки мира", "Ужин за полчаса", "Чай и кофе"]),
 ("Усадьба", "Хобби", "У", "#4D7C0F", ["Зимний сад", "Своими руками", "Дом из бруса", "Теплица"]),
 ("Вокруг света", "Познавательные", "ВС", "#0B7285", ["Горные дороги", "Рыбацкие деревни", "Поездом через страну", "Рассвет в пустыне"]),
]
D = {"Синтел": "Одинокая девушка ищет дракона, которого когда-то спасла и вырастила. Короткометражный фильм Blender Foundation."}
font = None
for f in (os.environ.get("DEMO_FONT", ""), "C:/Windows/Fonts/segoeuib.ttf", "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"):
    if f and os.path.exists(f): font = f; break
m = f'#EXTM3U url-tvg="{B}/epg.xml" x-tvg-url="{B}/epg.xml"\n'
x = '<?xml version="1.0" encoding="UTF-8"?>\n<tv>\n'; p = ''
now = int(time.time()); stamp = lambda s: time.strftime('%Y%m%d%H%M%S +0000', time.gmtime(s))
for i, (name, group, letters, color, shows) in enumerate(C, 1):
    im = Image.new('RGBA', (320, 200), (0, 0, 0, 0)); d = ImageDraw.Draw(im); d.rounded_rectangle((0, 0, 319, 199), 34, fill=color)
    ft = ImageFont.truetype(font, 120); b = d.textbbox((0, 0), letters, font=ft)
    d.text((160 - (b[0] + b[2]) / 2, 100 - (b[1] + b[3]) / 2), letters, font=ft, fill='white'); im.save(f'{out}/logo/{i}.png')
    m += (f'#EXTINF:-1 tvg-id="c{i}" tvg-logo="{B}/logo/{i}.png" catchup="default" catchup-days="7" '
          f'catchup-source="{B}/live/{i}.ts?utc=${{start}}" group-title="{group}",{name}\n{B}/live/{i}.ts\n')
    x += f'<channel id="c{i}"><display-name>{e(name)}</display-name><icon src="{B}/logo/{i}.png"/></channel>\n'
    long = (60, 90, 45, 75); base = now // 1800 * 1800 - (i * 25 % 55) * 60; base = now // 300 * 300 - 1200 if i == 2 else base; t, k = base, 0   # у «Кинозала» в эфире «Синтел»; первая передача идёт прямо сейчас
    def add(t, k):
        s = shows[k % 4]; q = long[(k + i) % 4] * 60
        return q, (f'<programme channel="c{i}" start="{stamp(t)}" stop="{stamp(t + q)}"><title>{e(s)}</title>'
                   f'<desc>{e(D.get(s, name + ", " + group.lower() + "."))}</desc></programme>\n')
    while t < now + 2 * 86400: q, s = add(t, k); p += s; t += q; k += 1
    t, k = base, -1
    while t > now - 3 * 86400: q = long[(k + i) % 4] * 60; t -= q; p += add(t, k)[1]; k -= 1
open(out + '/pl.m3u', 'w', encoding='utf-8', newline='\n').write(m); open(out + '/epg.xml', 'w', encoding='utf-8', newline='\n').write(x + p + '</tv>\n')
print(len(C), 'каналов')
