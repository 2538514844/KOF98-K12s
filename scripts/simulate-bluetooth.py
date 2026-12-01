"""Run two Android game loops in separate JVMs with simulated core/audio and ordered latency."""
import argparse
import csv
import json
import os
import hashlib
import shutil
from pathlib import Path
import queue
import socket
import subprocess
import sys
import threading
import time

ROOT = Path(__file__).resolve().parents[1]
BASE = ROOT / 'tooling/bluetooth-simulation'
PROBE = ROOT / 'host/BluetoothTimingProbe.java'
SCRIPT = Path(__file__).resolve()
JDK = Path(os.environ.get('K98_JDK', r'C:\Program Files\Eclipse Adoptium\jdk-21.0.12.101-hotspot')) / 'bin'
CASES = ['baseline', 'steady_medium', 'steady_slow', 'probed_jitter', 'menu_only',
         'pause_only', 'both_pause', 'audio_resume', 'radio_jitter', 'latency_change', 'core_slow', 'home_rematch']

def load(path):
    with path.open(encoding='utf-8') as stream:
        return list(csv.DictReader(stream))

def stats(rows, start, end):
    times = [int(row['endNs']) for row in rows]
    gaps = [(times[i] - times[i - 1]) / 1e6 for i in range(max(1, start), min(end, len(times)))]
    ordered = sorted(gaps)
    return {
        'frames': len(gaps),
        'fps': round(1000 * len(gaps) / sum(gaps), 2),
        'maxGapMs': round(max(gaps), 2),
        'p95GapMs': round(ordered[int((len(ordered) - 1) * .95)], 2),
        'over25ms': sum(g > 25 for g in gaps),
        'over50ms': sum(g > 50 for g in gaps),
    }

def summarize(output, cases, buffer):
    summary = {'method': 'Two JVMs, actual GameScreen + DuelLink + DuelRound; simulated native core/audio and ordered delayed socket delivery; 60 fps target.',
               'deviceTested': False, 'version': buffer, 'coreModel': '1ms busy work; core_slow uses 22ms', 'cases': {}}
    for name in cases:
        rows = [load(output / f'{name}-{side}-core.csv') for side in (0, 1)]
        sent = [{int(r['frame']): int(r['keys']) for r in load(output / f'{name}-{side}-sent.csv')} for side in (0, 1)]
        delays = [int((output / f'{name}-{side}-delay.txt').read_text()) for side in (0,1)]
        assert delays[0] == delays[1], f'negotiation mismatch {name}: {delays}'
        selected_delay = delays[0]
        result = {}
        for side in (0, 1):
            mismatches = []
            for r in rows[side]:
                f, actual = int(r['frame']), int(r['keys'])
                expected = 0 if f < selected_delay else sent[0][f] | (sent[1][f] << 16)
                if actual != expected:
                    mismatches.append(f)
            assert len(rows[side]) == 360, (name, side, 'incomplete run')
            result['host' if side == 0 else 'guest'] = {
                'selectedDelay': selected_delay,
                'framesChecked': len(rows[side]),
                'before': stats(rows[side], 30, 85),
                'trigger': stats(rows[side], 85, 135),
                'after': stats(rows[side], 180, 355),
                'inputMismatches': mismatches,
                'events': load(output / f'{name}-{side}-events.csv'),
            }
        summary['cases'][name] = result
        print(name + ': ' + ' | '.join(
            f"{peer} delay={r['selectedDelay']} before={r['before']['fps']} after={r['after']['fps']} fps"
            f" triggerMax={r['trigger']['maxGapMs']}ms afterMax={r['after']['maxGapMs']}ms"
            f" after>25ms={r['after']['over25ms']} mismatch={len(r['inputMismatches'])}"
            for peer, r in result.items()), flush=True)
    (output / 'summary.json').write_text(json.dumps(summary, indent=2), encoding='utf-8')
    assert not any(r['inputMismatches'] for c in summary['cases'].values() for r in c.values())

def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--cases', default=','.join(CASES))
    parser.add_argument('--classes', type=Path, default=ROOT / 'android/build/classes')
    parser.add_argument('--label', default='current')
    args = parser.parse_args()
    cases = args.cases.split(',')
    assert all(name in CASES for name in cases), cases
    assert args.label.replace('-','').replace('_','').isalnum(), 'label must be a filename-safe word'
    app = args.classes.resolve()
    buffer = args.label
    BASE.mkdir(parents=True, exist_ok=True)
    output = BASE / ('run-' + time.strftime('%Y%m%d-%H%M%S') + '-' + args.label)
    output.mkdir()
    classes = BASE / f'classes-delay{buffer}'
    classes.mkdir(exist_ok=True)
    shutil.copy2(PROBE, output / PROBE.name)
    shutil.copy2(SCRIPT, output / SCRIPT.name)
    hashes = {str(path): hashlib.sha256(path.read_bytes()).hexdigest()
              for path in (app / 'local/k98/GameScreen.class', app / 'local/k98/DuelRound.class',
                           app / 'local/k98/DuelLink.class')}
    (output / 'source-hashes.json').write_text(json.dumps(hashes, indent=2), encoding='utf-8')
    jars = sorted((ROOT / 'tooling/ui-gradle/caches/modules-2/files-2.1').rglob('*.jar'))
    jars += sorted((ROOT / 'host/settings-ui/build/aar-jars').glob('*.jar'))
    cp = os.pathsep.join(map(str, [classes, app,
                                  Path(os.environ.get('K98_SDK', 'G:/AndroidTools')) / 'platforms/android-35/android.jar', *jars]))
    subprocess.run([str(JDK / 'javac.exe'), '-proc:none', '-encoding', 'UTF-8',
                    '-cp', cp, '-d', str(classes), str(PROBE)], check=True)
    ports, holders = [], []
    for _ in cases:
        server = socket.socket()
        server.bind(('127.0.0.1', 0))
        ports.append(server.getsockname()[1])
        holders.append(server)
    for server in holders:
        server.close()
    flags = getattr(subprocess, 'CREATE_NO_WINDOW', 0)
    q = queue.Queue()
    processes = []
    def copy_output(side, process):
        with (output / f'peer-{side}.log').open('w', encoding='utf-8') as log:
            for line in process.stdout:
                log.write(line)
                log.flush()
                q.put((side, line.rstrip()))
    try:
        for side in (0, 1):
            temp = ROOT / f'tooling/ui-temp/probe-{side}'
            temp.mkdir(parents=True, exist_ok=True)
            command = [str(JDK / 'java.exe'), '-Xmx1g', f'-Djava.io.tmpdir={temp}',
                       f'-Dmaven.repo.local={ROOT / "tooling/ui-maven"}',
                       '-Drobolectric.dependency.repo.url=https://repo.maven.apache.org/maven2',
                       f'-Dk98.apk={ROOT / "release/KOF98-K12s.apk"}',
                       f'-Dk98.evidence={output}', f'-Dprobe.side={side}',
                       '-Dprobe.ports=' + ','.join(map(str, ports)),
                       '-Dprobe.cases=' + ','.join(cases), f'-Dprobe.output={output}',
                       '-cp', cp, 'org.junit.runner.JUnitCore', 'local.k98.BluetoothTimingProbe']
            process = subprocess.Popen(command, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                                       text=True, encoding='utf-8', errors='replace', creationflags=flags)
            processes.append(process)
            threading.Thread(target=copy_output, args=(side, process), daemon=True).start()
        deadline = time.monotonic() + max(90, len(cases) * 30)
        while any(p.poll() is None for p in processes):
            if time.monotonic() > deadline:
                raise TimeoutError('timing simulation exceeded deadline')
            try:
                side, line = q.get(timeout=1)
                print(f'peer{side}: {line}', flush=True)
            except queue.Empty:
                pass
        time.sleep(.2)
        while not q.empty():
            side, line = q.get_nowait()
            print(f'peer{side}: {line}', flush=True)
        if any(p.returncode for p in processes):
            raise RuntimeError('probe failed; see ' + str(output))
        summarize(output, cases, buffer)
        (BASE / 'latest.txt').write_text(str(output), encoding='utf-8')
        print('REPORT ' + str(output), flush=True)
    finally:
        for p in processes:
            if p.poll() is None:
                p.terminate()
                p.wait(timeout=10)

if __name__ == '__main__':
    main()
