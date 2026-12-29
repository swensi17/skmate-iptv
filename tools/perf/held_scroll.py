"""Frames while an arrow is held on the channel list, by `dumpsys gfxinfo`.

    python tools/perf/held_scroll.py playlist big.m3u        a made-up playlist of 2600 channels in 26 groups
    python tools/perf/held_scroll.py run NAME [repeats]      measures the list on screen: the cursor is on a channel

Run it on the same device for the build before and the build after, in turn: before, after, before, after.
Each line is one hold, down and up by turns; the last lines are the middle and the worst of them.
The device must let `adb shell` write to /dev/input (an emulator does).
"""
import json
import re
import statistics
import subprocess
import sys
import time

PACKAGE = "uz.skmate.iptv"
DOWN, UP = 108, 103
HOLD_SECS = 5
SLOW_MS = 1000 / 60


def sh(command):
    return subprocess.run(["adb", "shell", command], capture_output=True, encoding="utf8", errors="replace").stdout


def hold(code, secs):
    send = "for e in /dev/input/event*; do sendevent $e 1 %d %d; sendevent $e 0 0 0; done"
    sh(f"{send % (code, 1)}; sleep {secs}; {send % (code, 0)}")


def durations(dump):
    """Frame times in ms from `framestats`: at most the last 120 frames of each window."""
    found, head = [], None
    for line in dump.splitlines():
        cells = line.strip().rstrip(",").split(",")
        if cells[0] == "Flags":
            head = cells
        elif head and len(cells) == len(head) and cells[0].isdigit():
            row = dict(zip(head, map(int, cells)))
            if row["Flags"] == 0 and row["FrameCompleted"] > row["IntendedVsync"]:
                found.append((row["FrameCompleted"] - row["IntendedVsync"]) / 1e6)
    return found


def summary(dump):
    def number(pattern):
        found = re.search(pattern, dump)
        return int(found[1]) if found else -1

    total, janky = number(r"Total frames rendered: (\d+)"), number(r"Janky frames: (\d+)")
    last = durations(dump)
    return {
        "frames": total,
        "janky_pct": round(100 * janky / total, 1) if total > 0 else -1,
        "p50": number(r"50th percentile: (\d+)"),
        "p95": number(r"95th percentile: (\d+)"),
        "p99": number(r"99th percentile: (\d+)"),
        "last_slow_pct": round(100 * sum(t > SLOW_MS for t in last) / len(last), 1) if last else -1,
        "last_worst": round(max(last), 1) if last else -1,
    }


def run(name, repeats):
    # The first pass warms the pictures and the code up and is not counted.
    hold(DOWN, HOLD_SECS)
    time.sleep(2)
    rows = []
    for i in range(repeats):
        sh(f"dumpsys gfxinfo {PACKAGE} reset")
        hold(UP if i % 2 == 0 else DOWN, HOLD_SECS)
        time.sleep(1)
        rows.append(summary(sh(f"dumpsys gfxinfo {PACKAGE} framestats")))
        print(name, "up" if i % 2 == 0 else "down", json.dumps(rows[-1]), flush=True)
    for key in rows[0]:
        values = [row[key] for row in rows]
        worst = min(values) if key == "frames" else max(values)
        print(f"{name} {key}: middle {statistics.median(values)}, worst {worst}")


def playlist(path, channels=2600, group=100):
    with open(path, "w", encoding="utf8", newline="\n") as out:
        out.write("#EXTM3U\n")
        for i in range(channels):
            title = f"Group {i // group + 1}"
            out.write(f'#EXTINF:-1 tvg-id="c{i}" group-title="{title}",Channel {i + 1}\nhttp://10.0.2.2:8000/live/{i}.ts\n')


if __name__ == "__main__":
    if sys.argv[1:2] == ["playlist"] and len(sys.argv) == 3:
        playlist(sys.argv[2])
    elif sys.argv[1:2] == ["run"] and len(sys.argv) > 2:
        run(sys.argv[2], int(sys.argv[3]) if len(sys.argv) > 3 else 10)
    else:
        sys.exit(__doc__)
