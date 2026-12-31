import sys, zipfile, struct
def has_indy(b):
    n = struct.unpack('>H', b[8:10])[0]; i = 10; k = 1; cnt=0
    while k < n:
        t = b[i]; i += 1
        if t == 1: l = struct.unpack('>H', b[i:i+2])[0]; i += 2 + l
        elif t in (3,4,9,10,11,12,17,18):
            if t == 18: cnt+=1
            i += 4
        elif t in (5,6): i += 8; k += 1
        elif t in (7,8,16,19,20): i += 2
        elif t == 15: i += 3
        else: return -1
        k += 1
    return cnt
# Fails the build if app classes use invokedynamic: Android has no LambdaMetafactory
# and dx (unlike D8) does not desugar it.
z = zipfile.ZipFile(sys.argv[1]); bad = []
for n in z.namelist():
    if n.endswith('.class') and not n.startswith('META-INF'):
        c = has_indy(z.read(n))
        if c: bad.append(n)
        # also refuse calls into stdlib classes that use invokedynamic
        b = z.read(n)
        if b'kotlin/streams' in b or (b'kotlin/comparisons/ComparisonsKt' in b and any(
                t in b for t in (b'compareBy', b'nullsFirst', b'nullsLast', b'thenDescending', b'\x01\x00\x04then'))):
            bad.append(n + ' (calls a stdlib function that uses invokedynamic)')
if bad:
    print('invokedynamic found in:', *bad, sep='\n  '); sys.exit(1)
print('no invokedynamic in app classes')
