package com.teleport.so2.p0;

import com.teleport.so2.p4.StrVault;

import java.math.BigInteger;
import java.security.MessageDigest;

public final class Ed25519Verifier {
    private static final BigInteger P = new BigInteger(1, new byte[]{127,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-19});
    private static final BigInteger L = new BigInteger(1, new byte[]{16,0,0,0,0,0,0,0,0,0,0,0,0,0,0,0,20,-34,-7,-34,-94,-9,-100,-42,88,18,99,26,92,-11,-45,-19});
    private static final BigInteger D = new BigInteger(1, new byte[]{82,3,108,-18,43,111,-2,115,-116,-57,64,121,119,121,-24,-104,0,112,10,77,65,65,-40,-85,117,-21,77,-54,19,89,120,-93});
    private static final BigInteger I_CONST = new BigInteger(1, new byte[]{43,-125,36,-128,79,-63,-33,11,43,77,0,-103,61,-5,-41,-89,47,67,24,6,-83,47,-28,120,-60,-18,27,39,74,14,-96,-80});
    private static final BigInteger P58 = new BigInteger(1, new byte[]{15,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-1,-3});
    private static final BigInteger BX = new BigInteger(1, new byte[]{33,105,54,-45,-51,110,83,-2,-64,-92,-30,49,-3,-42,-36,92,105,44,-57,96,-107,37,-89,-78,-55,86,45,96,-113,37,-43,26});
    private static final BigInteger BY = new BigInteger(1, new byte[]{102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,102,88});
    private static final BigInteger TWO = BigInteger.valueOf(2L);
    private static final BigInteger TWO_D = D.shiftLeft(1).mod(P);
    private static final BigInteger[] BASE = new BigInteger[]{BX, BY, BigInteger.ONE, BX.multiply(BY).mod(P)};
    private static final BigInteger[] IDENT = new BigInteger[]{BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO};

    private Ed25519Verifier() {}

    private static BigInteger leToBigInt(byte[] src, int off, int len) {
        byte[] be = new byte[len];
        for (int i = 0; i < len; i++) {
            be[len - 1 - i] = src[off + i];
        }
        return new BigInteger(1, be);
    }

    private static BigInteger[] decodePoint(byte[] enc, int off) {
        int x0 = (enc[off + 31] >>> 7) & 1;
        byte[] be = new byte[32];
        for (int i = 0; i < 32; i++) {
            be[31 - i] = enc[off + i];
        }
        be[0] &= 0x7F;
        BigInteger y = new BigInteger(1, be);
        if (y.compareTo(P) >= 0) {
            return null;
        }
        BigInteger y2 = y.multiply(y).mod(P);
        BigInteger u = y2.subtract(BigInteger.ONE).mod(P);
        BigInteger v = D.multiply(y2).add(BigInteger.ONE).mod(P);
        BigInteger v3 = v.multiply(v).mod(P).multiply(v).mod(P);
        BigInteger v7 = v3.multiply(v3).mod(P).multiply(v).mod(P);
        BigInteger uv7 = u.multiply(v7).mod(P);
        BigInteger x = u.multiply(v3).mod(P).multiply(uv7.modPow(P58, P)).mod(P);
        BigInteger vx2 = v.multiply(x).mod(P).multiply(x).mod(P);
        if (!vx2.equals(u)) {
            BigInteger negU = P.subtract(u).mod(P);
            if (vx2.equals(negU)) {
                x = x.multiply(I_CONST).mod(P);
            } else {
                return null;
            }
        }
        if (x.signum() == 0 && x0 == 1) {
            return null;
        }
        if ((x.testBit(0) ? 1 : 0) != x0) {
            x = P.subtract(x);
        }
        return new BigInteger[]{x, y, BigInteger.ONE, x.multiply(y).mod(P)};
    }

    private static BigInteger[] pointAdd(BigInteger[] p1, BigInteger[] p2) {
        BigInteger a = p1[1].subtract(p1[0]).multiply(p2[1].subtract(p2[0])).mod(P);
        BigInteger b = p1[1].add(p1[0]).multiply(p2[1].add(p2[0])).mod(P);
        BigInteger c = TWO_D.multiply(p1[3]).mod(P).multiply(p2[3]).mod(P);
        BigInteger d = TWO.multiply(p1[2]).mod(P).multiply(p2[2]).mod(P);
        BigInteger e = b.subtract(a).mod(P);
        BigInteger f = d.subtract(c).mod(P);
        BigInteger g = d.add(c).mod(P);
        BigInteger h = b.add(a).mod(P);
        return new BigInteger[]{
            e.multiply(f).mod(P),
            g.multiply(h).mod(P),
            f.multiply(g).mod(P),
            e.multiply(h).mod(P)
        };
    }

    private static BigInteger[] scalarMult(BigInteger[] pt, BigInteger s) {
        BigInteger[] res = IDENT;
        BigInteger[] cur = pt;
        int bits = s.bitLength();
        for (int i = 0; i < bits; i++) {
            if (s.testBit(i)) {
                res = pointAdd(res, cur);
            }
            cur = pointAdd(cur, cur);
        }
        return res;
    }

    public static boolean verify(byte[] pubKey, byte[] msg, byte[] sig) {
        if (pubKey == null || pubKey.length != 32 || msg == null || sig == null || sig.length != 64) {
            return false;
        }
        try {
            BigInteger s = leToBigInt(sig, 32, 32);
            if (s.compareTo(L) >= 0) {
                return false;
            }
            BigInteger[] ptA = decodePoint(pubKey, 0);
            BigInteger[] ptR = decodePoint(sig, 0);
            if (ptA == null || ptR == null || (ptA[0].signum() == 0 && ptA[1].equals(BigInteger.ONE))) {
                return false;
            }
            MessageDigest md = MessageDigest.getInstance(StrVault.d(47291, new byte[]{-64,-88,12,78,6,-81,58}));
            md.update(sig, 0, 32);
            md.update(pubKey, 0, 32);
            md.update(msg, 0, msg.length);
            byte[] digest = md.digest();
            BigInteger k = leToBigInt(digest, 0, 64).mod(L);
            BigInteger[] lhs = scalarMult(BASE, s);
            BigInteger[] rhs = pointAdd(ptR, scalarMult(ptA, k));
            BigInteger dx = lhs[0].multiply(rhs[2]).subtract(rhs[0].multiply(lhs[2])).mod(P);
            BigInteger dy = lhs[1].multiply(rhs[2]).subtract(rhs[1].multiply(lhs[2])).mod(P);
            return dx.signum() == 0 && dy.signum() == 0;
        } catch (Throwable t) {
            return false;
        }
    }
}
