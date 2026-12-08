package app.linkledge.mobile;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class Linkwarden {
    record Bookmark(long id, String name, String url) {}
    record Page(List<Bookmark> links, Long next) {}
    record Account(String server, String token, boolean session) {}

    static class Failure extends IOException {
        final int status;
        final String code;
        Failure(int status, String code, String message) {
            super(message);
            this.status = status;
            this.code = code;
        }
    }

    private static final Pattern SHARED_URL = Pattern.compile("(?i)https?://[^\\s<>\\\"“”]+");

    static String serverAddress(String input) {
        String value = input.trim();
        if (value.isEmpty()) throw new IllegalArgumentException("Enter your Linkwarden server address.");
        if (!value.contains("://")) value = "https://" + value;
        URI uri = webAddress(value);
        if (uri == null || !"https".equalsIgnoreCase(uri.getScheme()) || uri.getRawQuery() != null || uri.getRawFragment() != null)
            throw new IllegalArgumentException("Enter the HTTPS server address, including its path if needed.");
        return uri.toASCIIString().replaceAll("/+$", "");
    }

    static URI webAddress(String text) {
        try {
            URI u = new URI(text);
            if (("http".equalsIgnoreCase(u.getScheme()) || "https".equalsIgnoreCase(u.getScheme()))
                    && u.getHost() != null && u.getRawUserInfo() == null && u.getPort() <= 65535) return u;
        } catch (Exception ignored) {}
        return null;
    }

    static String sharedLink(String text) {
        text = text.trim();
        if (webAddress(text) != null) return text;
        Matcher m = SHARED_URL.matcher(text);
        if (!m.find()) return "";
        String url = m.group();
        // A surrounding sentence may end with punctuation. Keep balanced URL parentheses.
        url = url.replaceFirst("[.,!;:]+$", "");
        while (url.endsWith(")") && url.chars().filter(c -> c == ')').count() > url.chars().filter(c -> c == '(').count())
            url = url.substring(0, url.length() - 1);
        return url;
    }

    static Account login(String server, String user, String password, String code) throws Exception {
        JSONObject credentials = new JSONObject().put("username", user).put("password", password)
                .put("sessionName", "Linkledge Android");
        if (!code.isEmpty()) credentials.put("code", code);
        String token = request(server, null, "POST", "session", credentials)
                .getJSONObject("response").getString("token");
        if (token.isBlank()) throw new IOException("The server returned an empty session.");
        return new Account(server, token, true);
    }

    static Page list(Account account, Long cursor) throws Exception {
        String query = "?sort=0" + (cursor == null ? "" : "&cursor=" + cursor);
        JSONArray rows;
        Long next = null;
        try {
            JSONObject result = request(account.server, account.token, "GET", "search" + query, null);
            if (result.opt("data") instanceof JSONArray array && array.length() == 0)
                return new Page(List.of(), null);
            JSONObject data = result.getJSONObject("data");
            rows = data.getJSONArray("links");
            if (!data.isNull("nextCursor")) next = data.getLong("nextCursor");
        } catch (Failure missing) {
            if (missing.status != 404 && missing.status != 405) throw missing;
            rows = request(account.server, account.token, "GET", "links" + query, null).getJSONArray("response");
            if (rows.length() > 0) next = rows.getJSONObject(rows.length()-1).getLong("id");
        }
        List<Bookmark> links = new ArrayList<>();
        for (int i = 0; i < rows.length(); i++) {
            JSONObject row = rows.getJSONObject(i);
            if (row.isNull("url")) continue;
            String url = row.getString("url");
            if (webAddress(url) == null) continue;
            String name = row.isNull("name") ? "" : row.getString("name").trim();
            links.add(new Bookmark(row.getLong("id"), name.isEmpty() ? url : name, url));
        }
        return new Page(links, next);
    }

    static void save(Account account, String url) throws Exception {
        JSONObject result = request(account.server, account.token, "POST", "links",
                new JSONObject().put("url", url).put("type", "url"));
        if (result.getJSONObject("response").getLong("id") <= 0)
            throw new IOException("The server did not confirm the save. Check your bookmarks before retrying.");
    }

    static long delete(Account account, long id) throws Exception {
        JSONObject result = request(account.server, account.token, "DELETE", "links/" + id, null);
        long deletedId = result.getJSONObject("response").getLong("id");
        if (deletedId != id) throw new IOException("Unexpected bookmark ID in delete response.");
        return deletedId;
    }

    static void revoke(Account account) throws Exception {
        request(account.server, account.token, "DELETE", "session", null);
    }

    private static JSONObject request(String server, String token, String method, String path, JSONObject body)
            throws IOException, JSONException {
        HttpURLConnection conn = (HttpURLConnection)new URL(serverAddress(server) + "/api/v1/" + path).openConnection();
        try {
            conn.setRequestMethod(method);
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(12000);
            conn.setReadTimeout(60000);
            conn.setUseCaches(false);
            conn.setRequestProperty("Accept", "application/json");
            if (token != null) conn.setRequestProperty("Authorization", "Bearer " + token);
            if (body != null) {
                byte[] bytes = body.toString().getBytes(StandardCharsets.UTF_8);
                conn.setDoOutput(true);
                conn.setFixedLengthStreamingMode(bytes.length);
                conn.setRequestProperty("Content-Type", "application/json; charset=utf-8");
                try (OutputStream out = conn.getOutputStream()) { out.write(bytes); }
            }
            int status = conn.getResponseCode();
            if (status >= 300 && status < 400)
                throw new Failure(status, "", "Enter the server’s final address. It redirected this request.");
            boolean ok = status >= 200 && status < 300;
            String raw = "";
            try (InputStream in = ok ? conn.getInputStream() : conn.getErrorStream()) {
                if (in != null) {
                    ByteArrayOutputStream out = new ByteArrayOutputStream();
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        if (out.size() + read > 24 * 1024 * 1024) throw new IOException("The server response is too large.");
                        out.write(buffer, 0, read);
                    }
                    raw = out.toString("UTF-8");
                }
            }
            if (!ok) {
                JSONObject detail;
                try { detail = new JSONObject(raw); } catch (JSONException badBody) { detail = new JSONObject(); }
                String message = detail.opt("response") instanceof String s ? s : detail.optString("message");
                if (message.isBlank() || message.length() > 500) message = "The server returned HTTP " + status + ".";
                throw new Failure(status, detail.optString("code"), message);
            }
            return new JSONObject(raw);
        } finally { conn.disconnect(); }
    }
}
