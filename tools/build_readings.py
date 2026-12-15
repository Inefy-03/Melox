"""Build the reading assets from the repository root with the sources in NOTICE.txt.

Install the generator dependency with python3 -m pip install zopfli==0.2.3.post1.
Android builds use the generated assets and do not need this dependency.
"""
import csv
import re
import sys
import zlib
from pathlib import Path
from struct import pack
from zopfli.zlib import compress

source = Path(sys.argv[1])
assets = Path('app/src/main/assets/readings')
ipa = source / 'mecab-ipadic'


def write_table(name, header, records):
    # Ordered UTF-16 keys allow binary search directly on the unpacked bytes.
    records.sort()
    size = sum(2 + len(key) * 2 + len(value) for key, value in records)
    data = bytearray(header + pack('>II', len(records), size))
    # Keep the temporary decode buffer small. Group similar fields for APK Deflate.
    for start in range(0, len(records), 8192):
        columns = [bytearray() for _ in range(7)]
        previous = ''
        for key, value in records[start:start + 8192]:
            shared = 0
            while shared < min(len(previous), len(key)) and previous[shared] == key[shared]:
                shared += 1
            columns[0].append(shared)
            columns[1].append(len(key) - shared)
            columns[2].extend(key[shared:].encode('utf-16-be'))
            previous = key
            if name == 'ja.dat':
                columns[3].extend(value[:2])
                columns[4].extend(value[2:4])
                columns[5].append(len(value))
                value = value[4:]
            columns[6].extend(value)
        for column in columns:
            data.extend(pack('>I', len(column)) + column)
    encoded = compress(bytes(data), numiterations=15)
    if zlib.decompress(encoded) != data:
        raise ValueError(f'Compression changed the dictionary payload: {name}')
    (assets / name).write_bytes(encoded)
    print(name, len(records), len(data))


def japanese():
    with (ipa / 'matrix.def').open() as f:
        size, width = map(int, next(f).split())
        assert size == width == 1316
        costs = bytearray()
        above = [0] * width
        previous = 0
        for i, line in enumerate(f):
            right, left, cost = map(int, line.split())
            assert (right, left) == divmod(i, size)
            delta = cost - above[left]
            above[left] = cost
            costs.extend(pack('>h', delta - previous))
            previous = delta
        assert len(costs) == size * size * 2
    candidates = {}
    for path in sorted(ipa.glob('*.csv')):
        with path.open(encoding='euc_jp') as f:
            for row in csv.reader(f):
                word, left, right, cost = row[:4]
                assert left == right
                if not re.fullmatch('[ぁ-ゖァ-ヺー々一-鿿]+', word):
                    continue
                reading = row[12] if row[4] == '助詞' else row[11]
                if row[4] == '助詞' and word == 'を':
                    reading = 'オ'
                if not re.fullmatch('[ぁ-ゖァ-ヺー]+', reading):
                    continue
                # Candidates with identical transitions can never beat the cheapest one.
                key = word, int(left)
                if key not in candidates or int(cost) < candidates[key][0]:
                    candidates[key] = int(cost), reading
    records = [(word, pack('>Hh', tag, cost) + bytes(ord(c) - 0x3000 for c in reading))
               for (word, tag), (cost, reading) in candidates.items()]
    assert len(records) > 300000
    write_table('ja.dat', pack('>H', size) + costs, records)


def cantonese():
    terms = {}
    for table in ['chars', 'words']:
        for line in (source / f'jyut6ping3.{table}.dict.yaml').read_text().splitlines():
            if line.startswith('#') or '\t' not in line:
                continue
            word, reading, *weights = line.split('\t')
            if not re.fullmatch('[㐀-鿿]+', word) or len(word) != len(reading.split()):
                continue
            weight = float(weights[0].rstrip('%')) if weights and weights[0] else 100
            if weight > terms.get(word, (-1,))[0]:
                terms[word] = weight, reading.split()
    assert len(terms) > 90000
    # Rime assigns equal weights to several common readings. Prefer the
    # usual standalone sense unless the full phrase overrides the character.
    for char, sound in zip('到會上生為', ['dou3', 'wui5', 'soeng6', 'sang1', 'wai6']):
        terms[char] = (100, [sound])
    # Tied homographs and simplified characters with multiple traditional forms.
    terms['一個人'] = (100, ['jat1', 'go3', 'jan4'])
    for word in ['放鬆', '輕鬆', '鬆開', '寬鬆', '鬆手', '鬆弛', '鬆懈']:
        if word in terms:
            terms[word.replace('鬆', '松')] = terms[word]
    variants = {}
    for line in (source / 'STCharacters.txt').read_text().splitlines():
        if line.startswith('#') or '\t' not in line:
            continue
        char, targets = line.split('\t')[:2]
        target = targets.split()[0]
        if len(char) == len(target) == 1 and target in terms and ord(char) <= 65535:
            variants[char] = target
    header = bytearray(pack('>H', len(variants)))
    for a, b in sorted(variants.items()):
        header.extend(pack('>HH', ord(a), ord(b)))
    sounds = sorted({sound for _, sounds in terms.values() for sound in sounds})
    ids = {sound: pack('>H', i) for i, sound in enumerate(sounds)}
    header.extend(pack('>H', len(ids)))
    for sound in sounds:
        header.extend(pack('>H', len(sound)) + sound.encode('ascii'))
    records = [(word, b''.join(ids[s] for s in sounds)) for word, (_, sounds) in terms.items()]
    write_table('yue.dat', header, records)


japanese()
cantonese()
