from pathlib import Path
import json, os, shutil, zipfile
from prepare_modrinth import load_bundle, resolve_release
version, kind = resolve_release(Path('.'))
tag = 'v' + (version.split('+', 1)[0] if kind == 'release' else version)
selection = os.environ['MINECRAFT']
loader = os.environ.get('LOADER', 'all')
if loader not in ('all', 'fabric', 'neoforge'):
    raise SystemExit('Unsupported loader')
if selection not in ('active', 'all'):
    tag = 'v' + version.split('+', 1)[0] + '+' + selection
if os.environ['GITHUB_REF_TYPE'] == 'tag' and os.environ['GITHUB_REF_NAME'] != tag:
    raise SystemExit('Tag must match modVersion: ' + tag)
dest = Path('build/release')
dest.mkdir(parents=True, exist_ok=True)
bundle = Path('build/modrinth')
release = version.split('+', 1)[0]
entries = load_bundle(bundle, release, selection)
shutil.copy2(entries[0]['notes'], dest / 'RELEASE-NOTES.md')
matrix = []
for entry in entries:
    name = 'guardian-' + entry['version'] + '.jar'
    if Path(entry['file']).name != name:
        raise SystemExit('Unexpected release filename')
    shutil.copy2(entry['file'], dest / name)
    if loader != 'all' and entry['loader'] != loader:
        continue
    dependencies = '\n'.join(d + '(required){curseforge:' + d + '}' for d in entry['dependencies'])
    matrix.append({**{k: entry[k] for k in ('version', 'minecraft', 'java', 'loader')},
                   'dependencies': dependencies})
if any(entry['minecraft'] == '1.21.1' for entry in entries):
    adapter = Path('worldedit-adapter/build/libs') / ('guardian-worldedit-' + version + '.jar')
    with zipfile.ZipFile(adapter) as archive:
        meta = json.loads(archive.read('fabric.mod.json'))
        if (meta.get('id'), meta.get('version'), meta.get('environment')) != ('guardian-worldedit', version, 'server'):
            raise SystemExit('Invalid WorldEdit runtime metadata')
    shutil.copy2(adapter, dest / ('guardian-worldedit-' + version + '-fabric.jar'))
with open(os.environ['GITHUB_OUTPUT'], 'a') as output:
    output.write('matrix=' + json.dumps({'include': matrix}, separators=(',', ':')) + '\n')
    output.write('version=' + release + '\ntag=' + tag + '\n')
    output.write('release_type=' + kind + '\nprerelease=' + str(kind != 'release').lower() + '\n')
