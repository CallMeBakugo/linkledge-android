package app.linkledge.mobile;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import org.json.JSONObject;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

final class SessionStore {
    private static final String ALIAS = "linkledge-session-v1";
    private final SharedPreferences prefs;
    SessionStore(Context context) { prefs = context.getSharedPreferences("account", Context.MODE_PRIVATE); }

    Linkwarden.Account read() throws Exception {
        String cipherText = prefs.getString("data", null);
        if (cipherText == null) return null;
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        byte[] iv = Base64.decode(prefs.getString("iv", ""), Base64.DEFAULT);
        cipher.init(Cipher.DECRYPT_MODE, key(), new GCMParameterSpec(128, iv));
        byte[] decoded = cipher.doFinal(Base64.decode(cipherText, Base64.DEFAULT));
        JSONObject json = new JSONObject(new String(decoded, StandardCharsets.UTF_8));
        return new Linkwarden.Account(Linkwarden.serverAddress(json.getString("server")), json.getString("token"), json.getBoolean("session"));
    }

    void write(Linkwarden.Account account) throws Exception {
        Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE, key());
        JSONObject json = new JSONObject().put("server", account.server()).put("token", account.token())
                .put("session", account.session());
        byte[] data = cipher.doFinal(json.toString().getBytes(StandardCharsets.UTF_8));
        if (!prefs.edit().putString("data", Base64.encodeToString(data, Base64.NO_WRAP))
                .putString("iv", Base64.encodeToString(cipher.getIV(), Base64.NO_WRAP)).commit())
            throw new java.io.IOException("Could not store the session.");
    }

    void clear() { prefs.edit().clear().apply(); }

    private static synchronized SecretKey key() throws Exception {
        KeyStore store = KeyStore.getInstance("AndroidKeyStore");
        store.load(null);
        if (store.containsAlias(ALIAS)) return (SecretKey)store.getKey(ALIAS, null);
        KeyGenerator generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        generator.init(new KeyGenParameterSpec.Builder(ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM).setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .build());
        return generator.generateKey();
    }
}
