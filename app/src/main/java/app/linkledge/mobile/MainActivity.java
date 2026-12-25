package app.linkledge.mobile;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.Intent;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.text.InputType;
import android.view.*;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.*;
import android.window.OnBackInvokedDispatcher;

import java.net.URI;
import java.util.*;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

public final class MainActivity extends Activity {
    private enum Page { LOGIN, LIST, SAVE }
    private static final int ADDRESS = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI;
    private static final int SECRET = InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_PASSWORD;
    private static long changes;
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    private final List<Linkwarden.Bookmark> bookmarks = new ArrayList<>();
    private final Set<Long> ids = new HashSet<>(), cursors = new HashSet<>();
    private Screen ui;
    private SessionStore store;
    private Linkwarden.Account account;
    private Page page;
    private int generation;
    private boolean externalShare, pendingSave, tokenLogin, sending, loading;
    private String server = "", username = "", draft = "";
    private EditText serverField, usernameField, secretField, codeField, linkField;
    private Button submit, alternate, more;
    private TextView status;
    private ListView list;
    private BaseAdapter adapter;
    private AlertDialog bookmarkDialog;
    private View menuAnchor;
    private Long next;
    private long seenChanges;
    private boolean initialLoadFailed;

    @Override public void onCreate(Bundle saved) {
        super.onCreate(saved);
        ui = new Screen(this, Palette.read(this), this::refreshTheme);
        store = new SessionStore(this);
        externalShare = Intent.ACTION_SEND.equals(getIntent().getAction());
        pendingSave = externalShare;
        if (externalShare) {
            CharSequence text = getIntent().getCharSequenceExtra(Intent.EXTRA_TEXT);
            if (text == null && getIntent().getClipData() != null && getIntent().getClipData().getItemCount() > 0) {
                var item = getIntent().getClipData().getItemAt(0);
                text = item.getText() != null ? item.getText() : item.getUri() == null ? "" : item.getUri().toString();
            }
            draft = Linkwarden.sharedLink(text == null ? "" : text.toString());
        }
        if (saved != null) {
            draft = saved.getString("draft", draft); pendingSave = saved.getBoolean("compose", pendingSave);
            server = saved.getString("server", ""); username = saved.getString("username", "");
            tokenLogin = saved.getBoolean("tokenLogin");
        }
        if (Build.VERSION.SDK_INT >= 33)
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(OnBackInvokedDispatcher.PRIORITY_DEFAULT, this::back);
        startAccountScreen();
    }

    private void startAccountScreen() {
        String problem = "";
        try { account = store.read(); }
        catch (Exception e) { store.clear(); account = null; problem = "Sign in again to unlock your session."; }
        if (account == null) loginScreen(problem);
        else if (pendingSave) saveScreen();
        else library(null);
    }

    @Override public void onRestart() {
        super.onRestart();
        refreshTheme();
        try {
            if (!Objects.equals(account, store.read())) {
                bookmarks.clear(); ids.clear(); startAccountScreen();
            } else if (page == Page.LIST && seenChanges != changes) library(null);
        } catch (Exception e) { startAccountScreen(); }
    }

    @Override public void onSaveInstanceState(Bundle out) {
        super.onSaveInstanceState(out);
        out.putBoolean("compose", pendingSave); out.putBoolean("tokenLogin", tokenLogin);
        out.putString("draft", page == Page.SAVE ? val(linkField) : draft);
        out.putString("server", page == Page.LOGIN ? val(serverField) : server);
        out.putString("username", page == Page.LOGIN && !tokenLogin ? val(usernameField) : username);
    }

    @Override public void onDestroy() { dismissBookmarkDialog(); super.onDestroy(); io.shutdown(); }

    private void begin(Page p) {
        dismissBookmarkDialog();
        page = p; generation++; sending = false; loading = false;
        ui.start();
    }

    private static String val(EditText field) { return field == null ? "" : field.getText().toString(); }

    // Redraw locally without restarting requests, discarding form input, or reloading bookmarks.
    private void refreshTheme() {
        Palette palette = Palette.read(this);
        if (palette == ui.palette) return;
        String message = status.getText().toString();
        boolean muted = status.getCurrentTextColor() == ui.muted;
        ui = new Screen(this, palette, this::refreshTheme);
        if (page == Page.LIST) {
            int first = list.getFirstVisiblePosition();
            int top = list.getChildCount() == 0 ? 0 : list.getChildAt(0).getTop();
            Button oldMore = more;
            ui.start();
            drawLibrary();
            more.setText(oldMore.getText());
            more.setEnabled(oldMore.isEnabled());
            more.setVisibility(oldMore.getVisibility());
            list.setSelectionFromTop(first, top);
        } else {
            String title = submit.getText().toString();
            ui.start();
            if (page == Page.LOGIN) {
                server = val(serverField);
                if (!tokenLogin) username = val(usernameField);
                EditText secret = secretField, code = codeField;
                drawLogin();
                secretField.setText(secret.getText());
                codeField.setText(code.getText());
                ((View)codeField.getTag()).setVisibility(((View)code.getTag()).getVisibility());
            } else {
                draft = val(linkField);
                drawSave();
            }
            setSending(sending, title);
        }
        if (muted) status.setTextColor(ui.muted);
        ui.say(status, message);
    }

    private void hideKeyboard() {
        View focus = getCurrentFocus();
        if (focus != null) ((InputMethodManager)getSystemService(INPUT_METHOD_SERVICE)).hideSoftInputFromWindow(focus.getWindowToken(), 0);
    }

    private void loginScreen(String message) {
        begin(Page.LOGIN);
        drawLogin();
        ui.say(status, message);
    }

    private void drawLogin() {
        ui.top(null);
        LinearLayout form = ui.form("Sign in");
        serverField = ui.field(form, "Linkwarden server", "https://links.example.com", ADDRESS, server);
        if (!tokenLogin) {
            usernameField = ui.field(form, "Username or email", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_EMAIL_ADDRESS, username);
            usernameField.setAutofillHints(View.AUTOFILL_HINT_USERNAME);
        }
        secretField = ui.field(form, tokenLogin ? "Access token" : "Password", "", SECRET, "");
        if (!tokenLogin) secretField.setAutofillHints(View.AUTOFILL_HINT_PASSWORD);
        if (tokenLogin) {
            form.addView(ui.text("Create a token in Linkwarden under Settings → Access Tokens.", 14, ui.muted));
            ui.gap(form, 16);
        }
        LinearLayout codeBox = ui.column();
        form.addView(codeBox);
        codeField = ui.field(codeBox, "Verification code", "", InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS, "");
        codeBox.setVisibility(View.GONE);
        codeField.setTag(codeBox);
        status = ui.status(form);
        submit = ui.button("Sign in", true);
        form.addView(submit, Screen.FULL, Screen.WRAP);
        submit.setOnClickListener(v -> checkLogin());
        alternate = ui.button(tokenLogin ? "Use a password" : "Use an access token", false);
        form.addView(alternate, Screen.FULL, Screen.WRAP);
        alternate.setOnClickListener(v -> {
            server = val(serverField);
            if (!tokenLogin) username = val(usernameField);
            tokenLogin = !tokenLogin; loginScreen("");
        });
        done(secretField, this::checkLogin); done(codeField, this::checkLogin);
    }

    private void done(EditText field, Runnable action) {
        field.setImeOptions(EditorInfo.IME_ACTION_DONE | EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING);
        field.setOnEditorActionListener((v, id, event) -> {
            if (id != EditorInfo.IME_ACTION_DONE) return false;
            action.run(); return true;
        });
    }

    private void checkLogin() {
        if (sending) return;
        try { server = Linkwarden.serverAddress(val(serverField)); }
        catch (IllegalArgumentException e) { ui.say(status, e.getMessage()); return; }
        if (!tokenLogin) username = val(usernameField).trim();
        if ((!tokenLogin && username.isEmpty()) || val(secretField).isBlank()) {
            ui.say(status, tokenLogin ? "Enter your access token." : "Enter your username and password."); return;
        }
        if (server.regionMatches(true, 0, "http://", 0, 7)) {
            new AlertDialog.Builder(this).setTitle("Connect over HTTP?")
                .setMessage("This connection sends your sign-in details unencrypted. Use HTTPS when available.")
                .setNegativeButton("Cancel", null).setPositiveButton("Connect", (d,w) -> performLogin()).show();
        } else performLogin();
    }

    private void performLogin() {
        hideKeyboard();
        boolean byToken = tokenLogin;
        String base = server, user = username, secret = val(secretField), code = val(codeField).trim();
        setSending(true, "Signing in…");
        run(() -> {
            Linkwarden.Account found = byToken ? new Linkwarden.Account(base, secret.trim(), false)
                    : Linkwarden.login(base, user, secret, code);
            // A pasted token needs a real authenticated request before it's accepted.
            Linkwarden.Page firstPage = byToken ? Linkwarden.list(found, null) : null;
            return new LoginResult(found, firstPage);
        }, result -> {
            try { store.write(result.account); }
            catch (Exception e) {
                if (result.account.session()) io.execute(() -> { try { Linkwarden.revoke(result.account); } catch (Exception ignored) {} });
                setSending(false, "Sign in"); ui.say(status, "Could not securely store the session on this device."); return;
            }
            account = result.account; secretField.setText(""); codeField.setText("");
            if (pendingSave) saveScreen(); else library(result.firstPage);
        }, e -> {
            setSending(false, "Sign in");
            if (!byToken && e instanceof Linkwarden.Failure f && (f.code.equals("EMAIL_NOT_VERIFIED") || f.code.equals("INVALID_VERIFICATION_CODE")
                    || f.getMessage().toLowerCase(Locale.ROOT).contains("verification code"))) {
                ((View)codeField.getTag()).setVisibility(View.VISIBLE);
                codeField.requestFocus(); ui.say(status, "Enter the verification code from Linkwarden.");
            } else ui.say(status, explain(e));
        });
    }

    private record LoginResult(Linkwarden.Account account, Linkwarden.Page firstPage) {}

    private void setSending(boolean busy, String title) {
        sending = busy;
        submit.setEnabled(!busy); submit.setAlpha(busy ? 0.65f : 1f); submit.setText(title);
        if (page == Page.LOGIN) {
            alternate.setEnabled(!busy); serverField.setEnabled(!busy); secretField.setEnabled(!busy);
            if (!tokenLogin) usernameField.setEnabled(!busy);
            codeField.setEnabled(!busy);
        } else if (page == Page.SAVE) linkField.setEnabled(!busy);
        if (busy) ui.say(status, "");
    }

    private void library(Linkwarden.Page firstPage) {
        begin(Page.LIST); seenChanges = changes;
        bookmarks.clear(); ids.clear(); cursors.clear(); next = null; initialLoadFailed = false;
        drawLibrary();
        if (firstPage == null) load(null); else showPage(firstPage, null);
    }

    private void drawLibrary() {
        LinearLayout bar = ui.top(this::menu);
        menuAnchor = bar.getChildAt(bar.getChildCount()-1);
        LinearLayout header = ui.column(); ui.pad(header, 22, 20);
        ui.heading(header, "Bookmarks"); ui.root.addView(header);
        status = ui.status(header);
        list = new ListView(this);
        list.setDivider(new android.graphics.drawable.ColorDrawable(ui.line));
        list.setDividerHeight(ui.dp(1));
        list.setFooterDividersEnabled(false);
        more = ui.button("Load more", false);
        LinearLayout footer = ui.column(); footer.addView(more);
        list.addFooterView(footer, null, false);
        more.setOnClickListener(v -> load(initialLoadFailed ? null : next));
        adapter = new BaseAdapter() {
            public int getCount() { return bookmarks.size(); }
            public Object getItem(int i) { return bookmarks.get(i); }
            public long getItemId(int i) { return bookmarks.get(i).id(); }
            public View getView(int i, View recycled, ViewGroup parent) {
                LinearLayout item = recycled instanceof LinearLayout r ? r : ui.bookmarkRow();
                var b = bookmarks.get(i);
                ui.rowText(item, b.name(), b.url());
                return item;
            }
        };
        list.setAdapter(adapter);
        list.setOnItemClickListener((p,v,i,id) -> { if (i < bookmarks.size()) bookmarkActions(bookmarks.get(i)); });
        ui.root.addView(list, new LinearLayout.LayoutParams(Screen.FULL, 0, 1));
        ui.rule(ui.root);
        LinearLayout bottom = ui.column(); ui.pad(bottom, 18, 10);
        Button add = ui.button("Save a link", true); bottom.addView(add, Screen.FULL, Screen.WRAP);
        add.setOnClickListener(v -> { pendingSave = true; draft = ""; saveScreen(); });
        ui.root.addView(bottom);
    }

    private void menu() {
        PopupMenu popup = new PopupMenu(this, menuAnchor);
        popup.getMenu().add("Refresh").setOnMenuItemClickListener(item -> { library(null); return true; });
        popup.getMenu().add("Sign out").setOnMenuItemClickListener(item -> { signOut(); return true; });
        popup.show();
    }

    private void load(Long cursor) {
        if (loading) return;
        loading = true; more.setVisibility(View.VISIBLE); more.setEnabled(false); more.setText("Loading…");
        ui.say(status, "");
        var current = account;
        run(() -> Linkwarden.list(current, cursor), result -> showPage(result, cursor), e -> {
            loading = false;
            if (expired(e)) return;
            initialLoadFailed = cursor == null;
            more.setEnabled(true); more.setText("Retry"); ui.say(status, explain(e));
        });
    }

    private void showPage(Linkwarden.Page result, Long cursor) {
        for (var item : result.links()) if (ids.add(item.id())) bookmarks.add(item);
        if (cursor != null) cursors.add(cursor);
        next = result.next();
        if (next != null && cursors.contains(next)) next = null;
        loading = false; initialLoadFailed = false;
        adapter.notifyDataSetChanged();
        more.setText("Load more"); more.setEnabled(true);
        more.setVisibility(next == null ? View.GONE : View.VISIBLE);
        if (bookmarks.isEmpty() && next == null) {
            status.setTextColor(ui.muted); ui.say(status, "No bookmarks yet.");
        }
    }

    private void dismissBookmarkDialog() {
        if (bookmarkDialog != null) {
            bookmarkDialog.dismiss();
            bookmarkDialog = null;
        }
    }

    private void bookmarkActions(Linkwarden.Bookmark item) {
        bookmarkDialog = new AlertDialog.Builder(this)
                .setTitle(item.name())
                .setMessage(item.url())
                .setPositiveButton("Open", (dialog, which) -> openBookmark(item))
                .setNeutralButton("Delete", (dialog, which) -> confirmDelete(item))
                .setNegativeButton("Cancel", null)
                .show();
        bookmarkDialog.getButton(AlertDialog.BUTTON_NEUTRAL).setTextColor(ui.error);
    }

    private void confirmDelete(Linkwarden.Bookmark item) {
        AlertDialog confirm = new AlertDialog.Builder(this)
                .setTitle("Delete bookmark?")
                .setMessage("Remove “" + item.name() + "” from Linkwarden? This cannot be undone.")
                .setNegativeButton("Cancel", null)
                .setPositiveButton("Delete", null)
                .show();
        bookmarkDialog = confirm;
        Button delete = confirm.getButton(AlertDialog.BUTTON_POSITIVE);
        delete.setTextColor(ui.error);
        delete.setOnClickListener(v -> {
            delete.setEnabled(false);
            delete.setText("Deleting…");
            confirm.getButton(AlertDialog.BUTTON_NEGATIVE).setEnabled(false);
            confirm.setCancelable(false);
            var current = account;
            run(() -> Linkwarden.delete(current, item.id()), deletedId -> {
                confirm.dismiss();
                bookmarkDeleted(deletedId);
            }, e -> {
                confirm.dismiss();
                // Linkwarden also returns 401 for shared collections without delete permission.
                status.setTextColor(ui.error);
                ui.say(status, e instanceof Linkwarden.Failure ? explain(e)
                        : "Deletion unconfirmed. Refresh your bookmarks before retrying.");
            });
        });
    }

    private void bookmarkDeleted(long id) {
        seenChanges = ++changes;
        bookmarks.removeIf(item -> item.id() == id);
        ids.remove(id);
        toast("Bookmark deleted");
        // The server uses a bookmark ID as the cursor. It must still exist for the next page.
        if (Objects.equals(next, id)) {
            if (bookmarks.isEmpty()) {
                library(null);
                return;
            }
            next = bookmarks.get(bookmarks.size() - 1).id();
        }
        adapter.notifyDataSetChanged();
        ui.say(status, "");
        if (bookmarks.isEmpty() && next == null) {
            status.setTextColor(ui.muted);
            ui.say(status, "No bookmarks yet.");
        }
    }

    private void openBookmark(Linkwarden.Bookmark item) {
        Intent open = new Intent(Intent.ACTION_VIEW, Uri.parse(item.url())).addCategory(Intent.CATEGORY_BROWSABLE);
        try { startActivity(open); }
        catch (ActivityNotFoundException e) { toast("No browser is available to open this link."); }
    }

    private void saveScreen() {
        begin(Page.SAVE);
        drawSave();
    }

    private void drawSave() {
        ui.top(null);
        LinearLayout form = ui.form("Save a link");
        linkField = ui.field(form, "Web address", "https://", ADDRESS, draft);
        status = ui.status(form);
        submit = ui.button("Save link", true); form.addView(submit, Screen.FULL, Screen.WRAP);
        submit.setOnClickListener(v -> save());
        Button cancel = ui.button("Cancel", false); form.addView(cancel, Screen.FULL, Screen.WRAP);
        cancel.setOnClickListener(v -> back());
        done(linkField, this::save);
    }

    private void save() {
        if (sending) return;
        String url = val(linkField).trim();
        URI valid = Linkwarden.webAddress(url);
        if (valid == null || url.length() > 2048) {
            ui.say(status, "Enter a full http:// or https:// web address, up to 2,048 characters."); return;
        }
        hideKeyboard(); draft = url;
        var current = account;
        setSending(true, "Saving…");
        run(() -> { Linkwarden.save(current, url); return true; }, ignored -> {
            changes++; toast("Link saved"); leaveComposer();
        }, e -> {
            setSending(false, "Save link");
            if (!expired(e)) ui.say(status, e instanceof Linkwarden.Failure ? explain(e)
                    : "Save unconfirmed. Check your bookmarks before retrying. " + explain(e));
        });
    }

    private void leaveComposer() {
        pendingSave = false; draft = "";
        if (externalShare) finish(); else library(null);
    }

    private boolean expired(Exception e) {
        if (!(e instanceof Linkwarden.Failure f) || f.status != 401) return false;
        if (page == Page.SAVE) draft = val(linkField);
        try { if (Objects.equals(account, store.read())) store.clear(); }
        catch (Exception ignored) { store.clear(); }
        server = account.server(); account = null;
        loginScreen("Your session expired. Sign in again.");
        return true;
    }

    private void signOut() {
        var old = account; account = null; server = old.server();
        store.clear(); bookmarks.clear(); ids.clear(); loginScreen("");
        if (old.session()) io.execute(() -> {
            try { Linkwarden.revoke(old); }
            catch (Exception e) { runOnUiThread(() -> {
                if (!isDestroyed()) toast("Signed out locally. You can revoke the session in Linkwarden.");
            }); }
        });
    }

    private void back() {
        if (sending) return;
        if (page == Page.SAVE) leaveComposer(); else finish();
    }
    // API 30–32 use this callback. Newer systems use OnBackInvokedDispatcher above.
    @android.annotation.SuppressLint("GestureBackNavigation")
    @Override public void onBackPressed() { back(); }
    private void toast(String s) { Toast.makeText(this, s, Toast.LENGTH_SHORT).show(); }

    private static String explain(Exception e) {
        if (e instanceof Linkwarden.Failure f) return f.getMessage();
        if (e instanceof javax.net.ssl.SSLException) return "Couldn't verify the server’s secure connection. Check its address and certificate.";
        if (e instanceof org.json.JSONException) return "Unexpected reply. Check that this is the address of your Linkwarden server.";
        return "Couldn't reach Linkwarden. Check your connection and server address.";
    }

    private <T> void run(Callable<T> task, Consumer<T> success, Consumer<Exception> failure) {
        int screen = generation;
        io.execute(() -> {
            try {
                T result = task.call();
                runOnUiThread(() -> { if (!isFinishing() && !isDestroyed() && screen == generation) success.accept(result); });
            } catch (Exception e) {
                runOnUiThread(() -> { if (!isFinishing() && !isDestroyed() && screen == generation) failure.accept(e); });
            }
        });
    }
}
