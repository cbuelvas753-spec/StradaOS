package com.stradaos.launcher;

import android.content.Context;
import android.content.SharedPreferences;
import android.os.Build;
import android.util.Base64;

import java.security.KeyStore;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * La API key de la IA (Claude, Gemini, Groq…) guardada cifrada (AES-GCM con una llave del almacén de llaves de Android,
 * que no sale del equipo). Android 6+. En Android 4.x y 5.x no hay ese almacén y se guarda como antes.
 * Una key vieja sin cifrar ("ai_key") se cifra la primera vez que se lee.
 */
final class SecureKey {
    private static final String ALIAS = "stradaos_ai_key";
    private static final String ENC = "ai_key_enc", PLAIN = "ai_key";

    private SecureKey() { }

    private static SharedPreferences p(Context c) { return c.getSharedPreferences("launcher", 0); }

    static boolean has(Context c) { return get(c).length() > 0; }

    static String get(Context c) {
        SharedPreferences sp = p(c);
        String enc = sp.getString(ENC, null);
        if (enc != null && Build.VERSION.SDK_INT >= 23) {
            try { return decrypt(enc); } catch (Throwable e) { Guard.log("SecureKey: " + e); return ""; }
        }
        String plain = sp.getString(PLAIN, "").trim();
        if (plain.length() > 0 && Build.VERSION.SDK_INT >= 23) put(c, plain);   // se cifra la key vieja
        return plain;
    }

    static void put(Context c, String v) {
        v = v == null ? "" : v.trim();
        SharedPreferences.Editor e = p(c).edit();
        if (v.length() == 0) { e.remove(ENC).remove(PLAIN).apply(); return; }
        if (Build.VERSION.SDK_INT >= 23) {
            try { e.putString(ENC, encrypt(v)).remove(PLAIN).apply(); return; }
            catch (Throwable t) { Guard.log("SecureKey: " + t); }
        }
        e.putString(PLAIN, v).remove(ENC).apply();
    }

    static void remove(Context c) { p(c).edit().remove(ENC).remove(PLAIN).apply(); }

    private static SecretKey key() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(ALIAS)) return ((KeyStore.SecretKeyEntry) ks.getEntry(ALIAS, null)).getSecretKey();
        KeyGenerator kg = KeyGenerator.getInstance("AES", "AndroidKeyStore");
        kg.init(new android.security.keystore.KeyGenParameterSpec.Builder(ALIAS,
                android.security.keystore.KeyProperties.PURPOSE_ENCRYPT | android.security.keystore.KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(android.security.keystore.KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(android.security.keystore.KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }

    private static String encrypt(String v) throws Exception {
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.ENCRYPT_MODE, key());
        byte[] iv = ci.getIV(), ct = ci.doFinal(v.getBytes("UTF-8"));
        byte[] all = new byte[1 + iv.length + ct.length];
        all[0] = (byte) iv.length;
        System.arraycopy(iv, 0, all, 1, iv.length);
        System.arraycopy(ct, 0, all, 1 + iv.length, ct.length);
        return Base64.encodeToString(all, Base64.NO_WRAP);
    }

    private static String decrypt(String s) throws Exception {
        byte[] all = Base64.decode(s, Base64.NO_WRAP);
        int n = all[0];
        byte[] iv = new byte[n];
        System.arraycopy(all, 1, iv, 0, n);
        Cipher ci = Cipher.getInstance("AES/GCM/NoPadding");
        ci.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
        return new String(ci.doFinal(all, 1 + n, all.length - 1 - n), "UTF-8");
    }
}
