package com.tdy.infra.push;

import java.math.BigInteger;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.SecureRandom;
import java.security.interfaces.ECPrivateKey;
import java.security.interfaces.ECPublicKey;
import java.security.spec.ECGenParameterSpec;
import java.util.Base64;

/**
 * VAPID 키 쌍 생성 도구 (PWA 푸시용, NFR-05).
 *
 * 실행: VS Code 실행 및 디버그 목록의 "VAPID 푸시 키 만들기" → F5
 *       (Eclipse: 이 파일 우클릭 → Run As → Java Application)
 *       Console 에 출력된 두 줄을 backend/application-local.yml 의 tdy.push 아래에 붙여넣는다.
 *
 * 외부 라이브러리 없이 JDK 기본 기능만 사용한다.
 * (web-push 라이브러리의 Utils.encode 는 BouncyCastle 전용 타입만 받고 개인키용이 없어서 쓰지 않음)
 *
 * VAPID 키 형식 (Web Push 표준, RFC 8292):
 *   공개키 = 0x04 + X좌표 32바이트 + Y좌표 32바이트  → 65바이트 → Base64 URL-safe(패딩 없음)
 *   개인키 = 비밀값 d 32바이트                        → 32바이트 → Base64 URL-safe(패딩 없음)
 */
public class VapidKeyGenerator {

    public static void main(String[] args) throws Exception {
        // P-256(secp256r1) 타원곡선 키 생성 — Web Push 가 요구하는 곡선
        KeyPairGenerator gen = KeyPairGenerator.getInstance("EC");
        gen.initialize(new ECGenParameterSpec("secp256r1"), new SecureRandom());
        KeyPair pair = gen.generateKeyPair();

        ECPublicKey pub = (ECPublicKey) pair.getPublic();
        ECPrivateKey priv = (ECPrivateKey) pair.getPrivate();

        // 공개키: 비압축 포맷(0x04 | X | Y)
        byte[] pubBytes = new byte[65];
        pubBytes[0] = 0x04;
        System.arraycopy(to32Bytes(pub.getW().getAffineX()), 0, pubBytes, 1, 32);
        System.arraycopy(to32Bytes(pub.getW().getAffineY()), 0, pubBytes, 33, 32);

        // 개인키: 비밀값 d 32바이트
        byte[] privBytes = to32Bytes(priv.getS());

        Base64.Encoder enc = Base64.getUrlEncoder().withoutPadding();
        System.out.println("# 아래 두 줄을 backend/application-local.yml 의 tdy.push 아래에 붙여넣으세요");
        System.out.println("    vapid-public: \"" + enc.encodeToString(pubBytes) + "\"");
        System.out.println("    vapid-private: \"" + enc.encodeToString(privBytes) + "\"");
    }

    /**
     * BigInteger → 정확히 32바이트(빅엔디언).
     * BigInteger.toByteArray() 는 부호 때문에 앞에 0x00 이 붙어 33바이트가 되거나,
     * 값이 작으면 31바이트 이하가 될 수 있어서 길이를 맞춰 준다.
     */
    private static byte[] to32Bytes(BigInteger n) {
        byte[] raw = n.toByteArray();
        byte[] out = new byte[32];
        if (raw.length > 32) {
            System.arraycopy(raw, raw.length - 32, out, 0, 32); // 앞의 부호 바이트 제거
        } else {
            System.arraycopy(raw, 0, out, 32 - raw.length, raw.length); // 앞을 0 으로 채움
        }
        return out;
    }
}
