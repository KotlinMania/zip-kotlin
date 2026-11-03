#!/usr/bin/env python3
"""Bounded local Kotlin ZIP validation; never invokes Gradle or publication."""
from pathlib import Path
import hashlib, io, json, os, struct, subprocess, zipfile
ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'build/zip-conversion-01'
OUT.mkdir(parents=True, exist_ok=True)
LIB = Path('/Applications/IntelliJ IDEA.app/Contents/plugins/Kotlin/kotlinc/lib')
JAVA = '/Library/Java/JavaVirtualMachines/graalvm-25.jdk/Contents/Home/bin/java'
SEARCH = [Path('/Users/sydney/.m2/repository'), Path('/Users/sydney/.gradle/caches/modules-2/files-2.1')]
def artifact(name):
    for root in SEARCH:
        matches = sorted(root.rglob(name))
        if matches: return matches[0]
    raise RuntimeError('Missing existing dependency: ' + name)
names = ['indexmap-kotlin-jvm-0.1.5.jar', 'thiserror-kotlin-jvm-0.2.1.jar', 'getrandom-kotlin-jvm-0.2.0.jar', 'kotlinx-datetime-jvm-0.8.0.jar', 'flate2-kotlin-jvm-0.1.1.jar']
deps = [artifact(n) for n in names]
# IndexMap's declared serde APIs require its existing transitive jars.
for n in ['serde-kotlin-jvm-0.1.12.jar', 'serde-core-jvm-0.1.12.jar', 'serde-derive-jvm-0.1.12.jar']:
    deps.append(artifact(n))
cp = os.pathsep.join(str(p) for p in [LIB/'kotlin-stdlib.jar', *deps])
common_sources = sorted((ROOT/'src/commonMain/kotlin').rglob('*.kt'))
sources = common_sources + [ROOT/'verification/kotlin-zip-core/ZipCoreCheck.kt']
source_hashes = {str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sources}
command = [JAVA, '-Xmx1g', '-XX:ActiveProcessorCount=2', '-cp', str(LIB/'*'), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-Werror', '-Xmulti-platform', '-Xcommon-sources='+','.join(str(p) for p in sources if '/commonMain/' in str(p)), '-opt-in=kotlin.ExperimentalUnsignedTypes', '-opt-in=kotlin.experimental.ExperimentalObjCRefinement', '-jvm-target', '21', '-cp', cp, '-d', str(OUT/'zip-core.jar'), *map(str,common_sources)]
r = subprocess.run(command, cwd=ROOT, capture_output=True, text=True, timeout=120)
(OUT/'zip-compile.log').write_text(r.stdout+r.stderr)
print('Kotlin ZIP compile:', r.returncode)
if r.returncode: print((r.stdout+r.stderr)[-9000:]); raise SystemExit(r.returncode)
check_command = [JAVA, '-Xmx1g', '-XX:ActiveProcessorCount=2', '-cp', str(LIB/'*'), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-Werror', '-jvm-target', '21', '-cp', str(OUT/'zip-core.jar')+os.pathsep+cp, '-d', str(OUT/'zip-core-check.jar'), str(ROOT/'verification/kotlin-zip-core/ZipCoreCheck.kt')]
r = subprocess.run(check_command,cwd=ROOT,capture_output=True,text=True,timeout=60)
(OUT/'zip-test-compile.log').write_text(r.stdout+r.stderr)
if r.returncode: print(r.stdout+r.stderr);raise SystemExit(r.returncode)
cp = str(OUT/'zip-core.jar')+os.pathsep+cp
(OUT/'production-classpath.txt').write_text(cp)
payload = ('Pure Kotlin ZIP interoperability 🌍\n'*90).encode()
b = io.BytesIO()
with zipfile.ZipFile(b,'w') as z:
    z.writestr('deflated.txt',payload,compress_type=zipfile.ZIP_DEFLATED)
    z.writestr('stored.txt',payload,compress_type=zipfile.ZIP_STORED)
    z.writestr('empty.txt',b'',compress_type=zipfile.ZIP_DEFLATED)
external = b.getvalue(); crc_bad = bytearray(external); central=external.index(b'PK\x01\x02');crc_bad[central+16] ^= 1
unsupported=bytearray(external);struct.pack_into('<H',unsupported,8,77);struct.pack_into('<H',unsupported,central+10,77)
args = [external,payload,bytes(crc_bad),bytes(unsupported),external[:30]]
r = subprocess.run([JAVA,'-Xmx1g','-XX:ActiveProcessorCount=2','-cp',str(OUT/'zip-core-check.jar')+os.pathsep+cp,'io.github.kotlinmania.zip.verification.ZipCoreCheck',*[v.hex() for v in args]],cwd=ROOT,capture_output=True,text=True,timeout=90)
(OUT/'zip-check.stdout').write_text(r.stdout);(OUT/'zip-check.stderr').write_text(r.stderr)
print('Kotlin ZIP contracts:',r.returncode)
if r.returncode: print(r.stdout[-1000:]+r.stderr[-4000:]);raise SystemExit(r.returncode)
line=next(l for l in r.stdout.splitlines() if l.startswith('ARCHIVE_HEX=')); generated=bytes.fromhex(line.partition('=')[2])
with zipfile.ZipFile(io.BytesIO(generated)) as z:
    assert z.testzip() is None
    assert z.read('stored.txt') == payload and z.read('deflated.txt') == payload
    assert z.read('empty.txt') == b''
    assert z.getinfo('stored.txt').compress_type == zipfile.ZIP_STORED
    assert z.getinfo('deflated.txt').compress_type == zipfile.ZIP_DEFLATED
assert source_hashes == {str(p.relative_to(ROOT)):hashlib.sha256(p.read_bytes()).hexdigest() for p in sources}
receipt={'sources':source_hashes,'dependencies':{str(p):hashlib.sha256(p.read_bytes()).hexdigest() for p in deps},'compile_exit':0,'kotlin_checks_exit':0,'python_zip_interoperability':'passed','source_unchanged':True,'production_jar_sha256':hashlib.sha256((OUT/'zip-core.jar').read_bytes()).hexdigest()}
(OUT/'zip-check-result.json').write_text(json.dumps(receipt,indent=2)+'\n')
(OUT/'runtime-classpath.txt').write_text(str(OUT/'zip-core-check.jar')+os.pathsep+cp)
(OUT/'kotlin-created.zip').write_bytes(generated)
print('Python ZIP interoperability: PASS; current common Kotlin sources unchanged during validation')
