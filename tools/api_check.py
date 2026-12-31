#!/usr/bin/env python3
"""List framework classes, methods and fields the app uses that are missing from an older
android.jar (default: API 26). Each hit must sit behind a Build.VERSION.SDK_INT check.
Usage: api_check.py app.jar old-android.jar"""
import struct, sys, zipfile

def parse(data):
    if data[:4] != b'\xca\xfe\xba\xbe':
        return None
    pos = 10
    n = struct.unpack('>H', data[8:10])[0]
    cp = [None] * n
    i = 1
    while i < n:
        t = data[pos]
        if t == 1:
            ln = struct.unpack('>H', data[pos+1:pos+3])[0]
            cp[i] = ('utf8', data[pos+3:pos+3+ln].decode('utf-8', 'replace')); pos += 3 + ln
        elif t in (3, 4):
            pos += 5
        elif t in (5, 6):
            pos += 9; i += 1
        elif t in (7, 8, 16, 19, 20):
            cp[i] = (t, struct.unpack('>H', data[pos+1:pos+3])[0]); pos += 3
        elif t in (9, 10, 11, 12, 17, 18):
            a, b = struct.unpack('>HH', data[pos+1:pos+5]); cp[i] = (t, a, b); pos += 5
        elif t == 15:
            pos += 4
        else:
            raise ValueError('cp tag %d' % t)
        i += 1
    u = lambda k: cp[k][1]
    cls = lambda k: u(cp[k][1])
    access, this, sup = struct.unpack('>HHH', data[pos:pos+6]); pos += 6
    ni = struct.unpack('>H', data[pos:pos+2])[0]; pos += 2
    ifaces = [cls(struct.unpack('>H', data[pos+2*j:pos+2*j+2])[0]) for j in range(ni)]; pos += 2 * ni
    members = set()
    for _ in range(2):
        cnt = struct.unpack('>H', data[pos:pos+2])[0]; pos += 2
        for _ in range(cnt):
            _, nm, ds, ac = struct.unpack('>HHHH', data[pos:pos+8]); pos += 8
            members.add(u(nm) + ':' + u(ds))
            for _ in range(ac):
                ln = struct.unpack('>I', data[pos+2:pos+6])[0]; pos += 6 + ln
    refs = []
    for e in cp:
        if e and e[0] in (9, 10, 11):
            nt = cp[e[2]]
            refs.append((cls(e[1]), u(nt[1]) + ':' + u(nt[2])))
        elif e and e[0] == 7:
            refs.append((u(e[1]), None))
    return cls(this), (cls(sup) if sup else None), ifaces, members, refs

def main():
    app, old = sys.argv[1], sys.argv[2]
    lib = {}
    with zipfile.ZipFile(old) as z:
        for n in z.namelist():
            if n.endswith('.class') and (n.startswith('android/') or n.startswith('java/') or n.startswith('javax/')):
                r = parse(z.read(n))
                if r: lib[r[0]] = r
    def has(c, m, seen=None):
        seen = seen or set()
        if c in seen: return False
        seen.add(c)
        e = lib.get(c)
        if e is None: return False
        if m is None or m in e[3]: return True
        if e[1] and has(e[1], m, seen): return True
        return any(has(i, m, seen) for i in e[2])
    missing = {}
    appc = {}
    with zipfile.ZipFile(app) as z:
        for n in z.namelist():
            if n.endswith('.class'):
                r = parse(z.read(n)); appc[r[0]] = r
    def owner(c, m, seen=None):
        # walk app classes until the member is found or a framework class is reached
        seen = seen or set()
        if c in seen: return None
        seen.add(c)
        e = appc.get(c)
        if e is None: return c
        if m in e[3]: return None
        for nxt in [e[1]] + e[2]:
            if nxt:
                o = owner(nxt, m, seen)
                if o and (o.startswith('android/')): return o
        return None
    with zipfile.ZipFile(app) as z:
        for n in z.namelist():
            if not n.endswith('.class'): continue
            r = appc[parse(z.read(n))[0]]
            for c, m in r[4]:
                c2 = c.lstrip('[').lstrip('L').rstrip(';')
                if m is not None and c2 in appc:
                    o = owner(c2, m)
                    if not o: continue
                    c2 = o
                if not (c2.startswith('android/') or c2.startswith('java/')): continue
                if c2.startswith('['): continue
                if has(c2, m): continue
                # members inherited from app superclasses that are framework classes are checked via c2 above
                missing.setdefault((c2, m), set()).add(r[0])
    for (c, m), users in sorted(missing.items(), key=lambda x: (x[0][0], x[0][1] or '')):
        print('%s %s  <- %s' % (c, m or '(class)', ', '.join(sorted(u.split('/')[-1] for u in users))))
    print('%d references not in the old API' % len(missing), file=sys.stderr)

main()
