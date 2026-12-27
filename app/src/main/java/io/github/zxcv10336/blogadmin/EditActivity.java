package io.github.zxcv10336.blogadmin;

import android.app.DatePickerDialog;
import android.content.Intent;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.net.Uri;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.MenuItem;
import android.view.View;
import android.widget.ArrayAdapter;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.PostsFragment;

import com.google.android.material.appbar.MaterialToolbar;
import com.google.android.material.button.MaterialButton;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.android.material.textfield.MaterialAutoCompleteTextView;
import com.google.android.material.textfield.TextInputEditText;
import com.google.android.material.textfield.TextInputLayout;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;

public class EditActivity extends BaseActivity {

    private MaterialToolbar toolbar;

    // 自动存草稿：每 25 秒静默落一次，忘了点「草稿」也不至于写完丢稿
    private final android.os.Handler autoSave = new android.os.Handler(android.os.Looper.getMainLooper());
    private final Runnable autoTick = this::autoSaveTick;
    private String lastAutoBody = "";
    private boolean autoPaused = false;
    private MaterialAutoCompleteTextView bookView;
    private TextInputEditText titleView, slugView, dateView, tagsView, descView, bodyView;
    private MaterialButton publishBtn, draftBtn, imageBtn, audioBtn, videoBtn;
    private View progress;

    private final LinkedHashMap<String, String> books = new LinkedHashMap<>();
    private final List<String> bookDirs = new ArrayList<>();
    private final List<String> bookNames = new ArrayList<>();
    private String selectedDir = "";

    private String editPath = "";
    /** 打开这一刻的内容指纹：返回时和它一样，就不该留草稿。 */
    private String origSig = "";
    private String editSha = "";
    private Doc doc = new Doc();
    private boolean slugTouched = false;
    private boolean loading = false;

    private final ActivityResultLauncher<String> pickImage =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) uploadImage(uri);
            });

    private final ActivityResultLauncher<String> pickAudio =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) uploadMedia(uri, KIND_AUDIO);
            });

    private final ActivityResultLauncher<String> pickVideo =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) uploadMedia(uri, KIND_VIDEO);
            });

    private final ActivityResultLauncher<String> pickFile =
            registerForActivityResult(new ActivityResultContracts.GetContent(), uri -> {
                if (uri != null) uploadFile(uri);
            });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_edit);

        toolbar = findViewById(R.id.toolbar);
        padTop(findViewById(R.id.toolbar));
        padBottom(findViewById(R.id.bottom_bar));
        toolbar.setNavigationOnClickListener(v -> finish());

        bookView = findViewById(R.id.book);
        titleView = findViewById(R.id.title);
        slugView = findViewById(R.id.slug);
        dateView = findViewById(R.id.date);
        tagsView = findViewById(R.id.tags);
        descView = findViewById(R.id.desc);
        bodyView = findViewById(R.id.body);
        final android.widget.TextView count = findViewById(R.id.body_count);
        bodyView.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                int n = s.toString().replaceAll("\\s", "").length();
                count.setText(String.format(Locale.CHINA, "%,d 字", n));
            }
        });
        publishBtn = findViewById(R.id.btn_publish);
        draftBtn = findViewById(R.id.btn_draft);
        imageBtn = findViewById(R.id.md_image);
        audioBtn = findViewById(R.id.md_audio);
        videoBtn = findViewById(R.id.md_video);

        editPath = getIntent().getStringExtra("path");
        String preBook = getIntent().getStringExtra("book");
        if (preBook != null) selectedDir = preBook;

        dateView.setText(U.now());
        dateView.setOnClickListener(v -> pickDate());

        slugView.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                slugTouched = true;
            }
        });
        titleView.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                if (!slugTouched) slugView.setText(Slug.make(s.toString()));
            }
        });

        bookView.setOnItemClickListener((parent, view, position, id) -> {
            if (position == bookNames.size() - 1) {
                createBookDialog();
            } else {
                selectedDir = bookDirs.get(position);
            }
        });

        findViewById(R.id.md_h2).setOnClickListener(v -> insert("\n## ", ""));
        findViewById(R.id.md_bold).setOnClickListener(v -> insert("**", "**"));
        findViewById(R.id.md_quote).setOnClickListener(v -> insert("\n> ", ""));
        findViewById(R.id.md_code).setOnClickListener(v -> insert("\n```\n", "\n```\n"));
        findViewById(R.id.md_link).setOnClickListener(v -> insert("[", "](https://)"));
        findViewById(R.id.md_more).setOnClickListener(v -> insert("\n<!-- more -->\n", ""));
        imageBtn.setOnClickListener(v -> pickImage.launch("image/*"));
        audioBtn.setOnClickListener(v -> pickAudio.launch("audio/*"));
        videoBtn.setOnClickListener(v -> pickVideo.launch("video/*"));
        findViewById(R.id.md_file).setOnClickListener(v -> pickFile.launch("*/*"));

        draftBtn.setOnClickListener(v -> saveDraft(true));
        publishBtn.setOnClickListener(v -> publish());

        toolbar.inflateMenu(R.menu.menu_edit);
        toolbar.setOnMenuItemClickListener(this::onMenu);

        loadBooks();
        if (editPath != null && !editPath.isEmpty()) {
            // 和「写文章」同一套界面，只是把已发布的内容填进来
            toolbar.setTitle("写文章");
            toolbar.setSubtitle("已发布 · 保存后更新");
            loadPost(editPath);
        } else {
            toolbar.setTitle("写文章");
            restoreDraft();
        }
        autoSave.postDelayed(autoTick, 25_000L);
    }

    private void autoSaveTick() {
        if (autoPaused) return;
        try {
            String body = text(bodyView);
            if (!body.trim().isEmpty() && !body.equals(lastAutoBody)) {
                lastAutoBody = body;
                saveDraft(false);
                String hm = java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT)
                        .format(new java.util.Date());
                toolbar.setSubtitle("草稿已自动保存 · " + hm);
            }
        } catch (Exception ignored) {
        }
        autoSave.postDelayed(autoTick, 25_000L);
    }

    @Override
    protected void onPause() {
        autoPaused = true;
        try {
            if (!text(bodyView).trim().isEmpty()) saveDraft(false);
        } catch (Exception ignored) {
        }
        super.onPause();
    }

    @Override
    protected void onResume() {
        super.onResume();
        autoPaused = false;
        autoSave.removeCallbacks(autoTick);
        autoSave.postDelayed(autoTick, 25_000L);
    }

    @Override
    protected void onDestroy() {
        autoSave.removeCallbacks(autoTick);
        super.onDestroy();
    }

    private boolean onMenu(@NonNull MenuItem item) {
        if (item.getItemId() == R.id.action_delete) {
            confirmDelete();
            return true;
        }
        if (item.getItemId() == R.id.action_open) {
            openInBrowser();
            return true;
        }
        return false;
    }

    // ---------- 数据 ----------

    private void loadBooks() {
        RepoLoader.loadCache(this, books);
        if (books.isEmpty()) {
            RepoLoader.load(this, new RepoLoader.Cb() {
                @Override public void ok(List<Post> posts, LinkedHashMap<String, String> b) {
                    books.clear();
                    books.putAll(b);
                    renderBooks();
                }
                @Override public void fail(String msg) { renderBooks(); }
            });
        }
        renderBooks();
    }

    private void renderBooks() {
        bookDirs.clear();
        bookNames.clear();
        for (String dir : books.keySet()) {
            bookDirs.add(dir);
            bookNames.add(books.get(dir) + "  ·  " + dir);
        }
        bookDirs.add("");
        bookNames.add("＋ 新建一本书…");
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_list_item_1, bookNames);
        bookView.setAdapter(adapter);
        bookView.setSimpleItems(bookNames.toArray(new String[0]));

        if (selectedDir.isEmpty() && !bookDirs.isEmpty()) selectedDir = bookDirs.get(0);

        int idx = bookDirs.indexOf(selectedDir);
        if (idx >= 0) bookView.setText(bookNames.get(idx), false);
    }

    private void loadPost(String path) {
        loading = true;
        setBusy(true, "读取中…");
        Work.io(() -> {
            try {
                Api.Content c = new Api(Prefs.get(this)).content(path);
                Doc d = Doc.parse(c.text);
                U.ui(() -> {
                    doc = d;
                    editSha = c.sha;
                    titleView.setText(d.str("title"));
                    String perm = d.str("permalink");
                    String slug = perm.isEmpty() ? "" : perm.replace("blog/", "").replace("/", "");
                    slugView.setText(slug.isEmpty() ? slugOf(path) : slug);
                    slugTouched = false;
                    dateView.setText(d.str("date").isEmpty() ? U.now() : d.str("date"));
                    List<String> tags = d.list("tags");
                    tagsView.setText(android.text.TextUtils.join(", ", tags));
                    descView.setText(d.str("description"));
                    bodyView.setText(d.body);
                    int slash = path.lastIndexOf('/');
                    String dir = path.substring("source/_posts/".length(), slash);
                    selectedDir = dir;
                    renderBooks();
                    setBusy(false, null);
                    loading = false;
                    origSig = sigNow();
                    checkDraftForPath(path);
                });
            } catch (Exception e) {
                U.ui(() -> {
                    setBusy(false, null);
                    loading = false;
                    U.toast(this, "读取失败：" + e.getMessage());
                });
            }
        });
    }

    private String slugOf(String path) {
        String name = path.substring(path.lastIndexOf('/') + 1);
        return name.endsWith(".md") ? name.substring(0, name.length() - 3) : name;
    }

    // ---------- 编辑动作 ----------

    private void insert(String before, String after) {
        int start = bodyView.getSelectionStart();
        int end = bodyView.getSelectionEnd();
        if (start < 0) start = bodyView.getText() == null ? 0 : bodyView.getText().length();
        if (end < start) end = start;
        Editable e = bodyView.getText();
        if (e == null) return;
        String sel = e.subSequence(start, end).toString();
        e.replace(start, end, before + sel + after);
        int caret = start + before.length() + sel.length();
        bodyView.setSelection(Math.min(caret, e.length()));
    }

    private void pickDate() {
        Calendar c = Calendar.getInstance();
        try {
            String s = dateView.getText().toString();
            if (s.length() >= 10) {
                c.set(Integer.parseInt(s.substring(0, 4)),
                        Integer.parseInt(s.substring(5, 7)) - 1,
                        Integer.parseInt(s.substring(8, 10)));
            }
        } catch (Exception ignored) {
        }
        new DatePickerDialog(this, (view, y, m, d) -> {
            c.set(y, m, d);
            String time = new SimpleDateFormat("HH:mm:ss", Locale.CHINA).format(Calendar.getInstance().getTime());
            dateView.setText(String.format(Locale.ROOT, "%04d-%02d-%02d %s", y, m + 1, d, time));
        }, c.get(Calendar.YEAR), c.get(Calendar.MONTH), c.get(Calendar.DAY_OF_MONTH)).show();
    }

    private void createBookDialog() {
        View v = getLayoutInflater().inflate(R.layout.dialog_new_book, null);
        TextInputEditText dirView = v.findViewById(R.id.dir);
        TextInputEditText nameView = v.findViewById(R.id.name);
        TextInputLayout dirLayout = v.findViewById(R.id.dir_layout);
        new Dialogs(this)
                .setTitle("新建一本书")
                .setView(v)
                .setNegativeButton("取消", (d, w) -> renderBooks())
                .setPositiveButton("创建", (d, w) -> {
                    String dir = Slug.valid(dirView.getText() == null ? "" : dirView.getText().toString());
                    if (dir.isEmpty()) dir = "book-" + System.currentTimeMillis() / 1000 % 100000;
                    String name = nameView.getText() == null ? "" : nameView.getText().toString().trim();
                    if (dir.isEmpty() || name.isEmpty()) {
                        U.toast(this, "目录和书名都要填");
                        renderBooks();
                        return;
                    }
                    createBook(dir, name, dirLayout);
                })
                .show();
    }

    private void createBook(String dir, String name, TextInputLayout layout) {
        setBusy(true, "创建中…");
        Work.io(() -> {
            try {
                String text = "---\ntitle: " + name + "\ndate: " + U.now()
                        + "\ncategory: " + name + "\norder: 1\ndescription: \npublished: false\ncomments: false\n---\n";
                new Api(Prefs.get(this)).putText("source/_posts/" + dir + "/index.md", text,
                        "新建书架：" + name, null);
                U.ui(() -> {
                    books.put(dir, name);
                    selectedDir = dir;
                    renderBooks();
                    setBusy(false, null);
                    U.toast(this, "书架已创建");
                });
            } catch (Exception e) {
                U.ui(() -> {
                    setBusy(false, null);
                    U.toast(this, "创建失败：" + e.getMessage());
                });
            }
        });
    }

    // ---------- 保存 ----------

    // ---------- 草稿：只有真改过才留，没改就删 ----------

    private static final String DRAFT_PREFIX = "draft:";

    /** 编辑器当前内容的指纹。进 md 的七个字段全算上，动一个字节就不算一样。 */
    private String sigNow() {
        return sigOf(text(titleView), text(slugView), selectedDir == null ? "" : selectedDir,
                text(dateView), text(tagsView), text(descView), text(bodyView));
    }

    private static String sigOf(String title, String slug, String book, String date,
                                String tags, String desc, String body) {
        String raw = nz(title) + "\u0001" + nz(slug) + "\u0001" + nz(book) + "\u0001"
                + nz(date) + "\u0001" + nz(tags) + "\u0001" + nz(desc) + "\u0001" + nz(body);
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-1");
            byte[] b = md.digest(raw.getBytes("UTF-8"));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(raw.hashCode());
        }
    }

    private static String sigOf(org.json.JSONObject o) {
        return sigOf(o.optString("title"), o.optString("slug"), o.optString("book"),
                o.optString("date"), o.optString("tags"), o.optString("desc"), o.optString("body"));
    }

    private static String nz(String s) { return s == null ? "" : s; }

    private String draftKey() {
        return DRAFT_PREFIX + (editPath == null || editPath.isEmpty() ? "new" : editPath);
    }

    private void saveDraft(boolean toast) {
        try {
            String key = draftKey();
            String sig = sigNow();
            // 和打开时一字不差：这不是草稿，点开看看就返回不该变成一篇「未提交的改动」
            if (sig.equals(origSig)) {
                Prefs.get(this).removeDraft(key);
                if (toast) U.toast(this, "内容没有改动，不留草稿");
                return;
            }
            org.json.JSONObject o = new org.json.JSONObject();
            o.put("title", text(titleView));
            o.put("slug", text(slugView));
            o.put("book", selectedDir);
            o.put("date", text(dateView));
            o.put("tags", text(tagsView));
            o.put("desc", text(descView));
            o.put("body", text(bodyView));
            o.put("path", editPath == null ? "" : editPath);
            o.put("h", sig);
            o.put("at", System.currentTimeMillis());
            Prefs.get(this).saveDraft(key, o.toString());
            if (toast) U.toast(this, "草稿已存到手机（还没提交）");
        } catch (Exception e) {
            if (toast) U.toast(this, "存草稿失败：" + e.getMessage());
        }
    }

    /** 把草稿里的字段填回界面，恢复与「从列表续写」共用。 */
    private void applyDraft(org.json.JSONObject o) {
        titleView.setText(o.optString("title"));
        slugView.setText(o.optString("slug"));
        String book = o.optString("book");
        if (!book.isEmpty()) {
            selectedDir = book;
            renderBooks();
        }
        dateView.setText(o.optString("date", U.now()));
        tagsView.setText(o.optString("tags"));
        descView.setText(o.optString("desc"));
        bodyView.setText(o.optString("body"));
        slugTouched = true;
    }

    private void restoreDraft() {
        String json = Prefs.get(this).loadDraft(DRAFT_PREFIX + "new");
        if (json == null) {
            origSig = sigNow();
            return;
        }
        try {
            org.json.JSONObject o = new org.json.JSONObject(json);
            if (sigOf(o).equals(sigNow())) {
                // 内容和空白稿一样，等于没写东西
                Prefs.get(this).removeDraft(DRAFT_PREFIX + "new");
                origSig = sigNow();
                return;
            }
            applyDraft(o);
            origSig = sigNow();
            U.toast(this, "已恢复上次的草稿");
        } catch (Exception ignored) {
            origSig = sigNow();
        }
    }

    /**
     * 打开已发布的文章后看有没有它的草稿。
     * 草稿内容和线上一致 → 早就发过了，静默清掉；不一致才问要不要接着改。
     */
    private void checkDraftForPath(String path) {
        final String key = DRAFT_PREFIX + path;
        String json = Prefs.get(this).loadDraft(key);
        if (json == null) return;
        final org.json.JSONObject o;
        try {
            o = new org.json.JSONObject(json);
        } catch (Exception e) {
            Prefs.get(this).removeDraft(key);
            return;
        }
        if (sigOf(o).equals(origSig)) {
            Prefs.get(this).removeDraft(key);
            return;
        }
        io.github.zxcv10336.blogadmin.ui.AppDialog.sheet(this,
                "这篇有未提交的改动",
                "上次改到一半退出了，要用手机里的草稿接着改吗？",
                new String[]{"接着改（用草稿）", "丢掉草稿，看线上的"},
                1,
                i -> {
                    if (i == 0) applyDraft(o);
                    else Prefs.get(this).removeDraft(key);
                });
    }

    private void publish() {
        if (loading) return;
        String title = text(titleView).trim();
        String body = text(bodyView).trim();
        String slug = Slug.valid(text(slugView));
        String date = text(dateView).trim();
        if (title.isEmpty()) {
            U.toast(this, "标题不能为空");
            return;
        }
        if (body.isEmpty()) {
            U.toast(this, "正文不能为空");
            return;
        }
        if (slug.isEmpty()) slug = Slug.make(title);
        if (selectedDir == null || selectedDir.isEmpty()) {
            U.toast(this, "先选一本书（没有就新建一本）");
            return;
        }
        if (date.isEmpty()) date = U.now();

        List<String> tags = new ArrayList<>();
        for (String t : text(tagsView).split("[,，]")) {
            if (!t.trim().isEmpty()) tags.add(t.trim());
        }
        String desc = text(descView).trim();
        String newPath = "source/_posts/" + selectedDir + "/" + slug + ".md";

        doc.ordered(title, date, "blog/" + slug + "/", tags, desc);
        doc.body = body;
        final String content = doc.render();
        final String oldPath = editPath == null ? "" : editPath;
        final String oldSha = editSha;
        final String finalDate = date;

        setBusy(true, "提交中…");
        Work.io(() -> {
            try {
                Api api = new Api(Prefs.get(this));
                String msg = oldPath.isEmpty() ? ("新文章：" + title) : ("更新文章：" + title);
                String sha = newPath.equals(oldPath) ? oldSha : null;
                api.putText(newPath, content, msg, sha);
                if (!oldPath.isEmpty() && !newPath.equals(oldPath)) {
                    api.delete(oldPath, oldSha, "移动文章：" + title);
                }
                // 发出去以后这篇的草稿全部作废：新稿位、旧路径、新路径都可能存过
                Prefs.get(this).removeDraft(DRAFT_PREFIX + "new");
                Prefs.get(this).removeDraft(DRAFT_PREFIX + (oldPath.isEmpty() ? "new" : oldPath));
                Prefs.get(this).removeDraft(DRAFT_PREFIX + newPath);
                PostsFragment.markDirty();
                U.ui(() -> {
                    setBusy(false, null);
                    U.toast(this, "已提交，正在自动部署");
                    startActivity(new Intent(this, DeployActivity.class));
                    finish();
                });
            } catch (Exception e) {
                U.ui(() -> {
                    setBusy(false, null);
                    U.toast(this, "提交失败：" + e.getMessage());
                });
            }
        });
    }

    private void confirmDelete() {
        if (editPath == null || editPath.isEmpty()) {
            finish();
            return;
        }
        new Dialogs(this)
                .setTitle("删除这篇？")
                .setMessage("会从仓库删掉 " + editPath)
                .setNegativeButton("取消", null)
                .setPositiveButton("删除", (d, w) -> {
                    setBusy(true, "删除中…");
                    Work.io(() -> {
                        try {
                            new Api(Prefs.get(this)).delete(editPath, editSha, "删除文章");
                            PostsFragment.markDirty();
                            U.ui(() -> {
                                setBusy(false, null);
                                U.toast(this, "已删除");
                                finish();
                            });
                        } catch (Exception e) {
                            U.ui(() -> {
                                setBusy(false, null);
                                U.toast(this, "删除失败：" + e.getMessage());
                            });
                        }
                    });
                }).show();
    }

    private void openInBrowser() {
        String url;
        if (editPath != null && !editPath.isEmpty()) {
            String perm = doc.str("permalink");
            url = App.siteBase() + "/" + (perm.isEmpty() ? "blog/" + slugOf(editPath) + "/" : perm);
        } else {
            U.toast(this, "还没发布，没有链接");
            return;
        }
        startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)));
    }

    // ---------- 图片 ----------

    private void uploadImage(Uri uri) {
        setBusy(true, "处理图片…");
        Work.io(() -> {
            try {
                byte[] data = compress(uri);
                if (data == null) throw new Exception("图片读取失败");
                String name = "img-" + new SimpleDateFormat("yyMMdd-HHmmss", Locale.ROOT).format(new java.util.Date()) + ".jpg";
                new Api(Prefs.get(this)).putBinary("source/images/" + name, data, "上传图片：" + name);
                U.ui(() -> {
                    setBusy(false, null);
                    insert("![](" + "/images/" + name + ")\n", "");
                    U.toast(this, "图片已上传");
                });
            } catch (Exception e) {
                U.ui(() -> {
                    setBusy(false, null);
                    U.toast(this, "上传失败：" + e.getMessage());
                });
            }
        });
    }

    private static final int KIND_AUDIO = 1;
    private static final int KIND_VIDEO = 2;
    private static final long MEDIA_LIMIT = 30L * 1024 * 1024;

    /** 音频 / 视频：原样上传到 source/media/，正文插入 HTML5 播放器标签。 */
    private void uploadMedia(Uri uri, int kind) {
        setBusy(true, kind == KIND_AUDIO ? "处理音频…" : "处理视频…");
        Work.io(() -> {
            try {
                String ext = extOf(uri, kind == KIND_AUDIO ? "mp3" : "mp4");
                byte[] data = readBytes(uri, MEDIA_LIMIT);
                String prefix = kind == KIND_AUDIO ? "audio-" : "video-";
                String name = prefix + new SimpleDateFormat("yyMMdd-HHmmss", Locale.ROOT)
                        .format(new java.util.Date()) + "." + ext;
                new Api(Prefs.get(this)).putBinary("source/media/" + name, data, "上传媒体：" + name);
                String tag = kind == KIND_AUDIO
                        ? "<audio controls preload=\"none\" src=\"/media/" + name + "\"></audio>"
                        : "<video controls playsinline preload=\"metadata\" src=\"/media/" + name + "\"></video>";
                U.ui(() -> {
                    setBusy(false, null);
                    insert("\n" + tag + "\n", "");
                    U.toast(this, kind == KIND_AUDIO ? "音频已插入" : "视频已插入");
                });
            } catch (Exception e) {
                U.ui(() -> {
                    setBusy(false, null);
                    U.toast(this, "上传失败：" + e.getMessage());
                });
            }
        });
    }

    private static final long FILE_LIMIT = 40L * 1024 * 1024;

    /** 附件（pdf、压缩包、表格、字体……）：原样上传到 source/files/，正文插一条下载链接。 */
    private void uploadFile(Uri uri) {
        String raw = fileNameOf(uri);
        setBusy(true, "上传附件…");
        Work.io(() -> {
            try {
                String ext = extOf(uri, "bin");
                byte[] data = readBytes(uri, FILE_LIMIT);
                String base = raw == null ? "file" : raw.replaceAll("\\.[^.]*$", "");
                base = base.replaceAll("[\\\\/:*?\"<>|\\s]+", "-");
                if (base.length() > 40) base = base.substring(0, 40);
                if (base.isEmpty()) base = "file";
                String name = base + "-" + new SimpleDateFormat("yyMMdd-HHmmss", Locale.ROOT)
                        .format(new java.util.Date()) + "." + ext;
                new Api(Prefs.get(this)).putBinary("source/files/" + name, data, "上传附件：" + name);
                String label = raw == null || raw.isEmpty() ? name : raw;
                String tag = "[" + label + "](/files/" + name + ")";
                U.ui(() -> {
                    setBusy(false, null);
                    insert("\n" + tag + "\n", "");
                    U.toast(this, "附件已插入");
                });
            } catch (Exception e) {
                U.ui(() -> {
                    setBusy(false, null);
                    U.toast(this, "上传失败：" + e.getMessage());
                });
            }
        });
    }

    private String fileNameOf(Uri uri) {
        String name = null;
        try (android.database.Cursor c = getContentResolver()
                .query(uri, null, null, null, null)) {
            if (c != null && c.moveToFirst()) {
                int idx = c.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME);
                if (idx >= 0) name = c.getString(idx);
            }
        } catch (Exception ignored) {
        }
        if (name == null) name = uri.getLastPathSegment();
        return name;
    }

    private byte[] readBytes(Uri uri, long limit) throws Exception {
        InputStream in = getContentResolver().openInputStream(uri);
        if (in == null) throw new Exception("无法读取文件");
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[64 * 1024];
        long total = 0;
        int n;
        while ((n = in.read(buf)) > 0) {
            total += n;
            if (total > limit) {
                in.close();
                throw new Exception("文件超过 30MB，请先压缩后再导入");
            }
            out.write(buf, 0, n);
        }
        in.close();
        return out.toByteArray();
    }

    private String extOf(Uri uri, String fallback) {
        String type = getContentResolver().getType(uri);
        if (type != null) {
            String t = type.toLowerCase(Locale.ROOT);
            if (t.contains("mpeg") || t.contains("mp3")) return "mp3";
            if (t.contains("mp4") && t.startsWith("audio")) return "m4a";
            if (t.contains("mp4")) return "mp4";
            if (t.contains("quicktime")) return "mov";
            if (t.contains("webm")) return "webm";
            if (t.contains("wav") || t.contains("wave")) return "wav";
            if (t.contains("ogg") || t.contains("opus")) return "ogg";
            if (t.contains("aac")) return "aac";
            if (t.contains("3gpp")) return "3gp";
            if (t.contains("flac")) return "flac";
        }
        String last = uri.getLastPathSegment();
        if (last != null) {
            int dot = last.lastIndexOf('.');
            if (dot > 0 && dot < last.length() - 1) {
                String e = last.substring(dot + 1).toLowerCase(Locale.ROOT);
                if (e.length() <= 5 && e.matches("[a-z0-9]+")) return e;
            }
        }
        return fallback;
    }

    private byte[] compress(Uri uri) throws Exception {
        BitmapFactory.Options bounds = new BitmapFactory.Options();
        bounds.inJustDecodeBounds = true;
        InputStream in = getContentResolver().openInputStream(uri);
        BitmapFactory.decodeStream(in, null, bounds);
        if (in != null) in.close();
        int sample = 1;
        while (bounds.outWidth / sample > 2400 || bounds.outHeight / sample > 2400) sample *= 2;

        BitmapFactory.Options opts = new BitmapFactory.Options();
        opts.inSampleSize = sample;
        in = getContentResolver().openInputStream(uri);
        Bitmap bmp = BitmapFactory.decodeStream(in, null, opts);
        if (in != null) in.close();
        if (bmp == null) return null;

        int max = 1800;
        float scale = Math.min(1f, (float) max / Math.max(bmp.getWidth(), bmp.getHeight()));
        if (scale < 1f) {
            bmp = Bitmap.createScaledBitmap(bmp, Math.round(bmp.getWidth() * scale),
                    Math.round(bmp.getHeight() * scale), true);
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        bmp.compress(Bitmap.CompressFormat.JPEG, 86, out);
        return out.toByteArray();
    }

    // ---------- 小工具 ----------

    private String text(TextInputEditText v) {
        return v.getText() == null ? "" : v.getText().toString();
    }

    private void setBusy(boolean busy, String label) {
        publishBtn.setEnabled(!busy);
        draftBtn.setEnabled(!busy);
        imageBtn.setEnabled(!busy);
        audioBtn.setEnabled(!busy);
        videoBtn.setEnabled(!busy);
        publishBtn.setText(busy ? (label == null ? "处理中…" : label) : getString(R.string.save));
    }

    @Override
    public void onBackPressed() {
        // 还没读到内容就返回，别把一张空表存成「未提交的改动」
        if (!loading) saveDraft(false);
        super.onBackPressed();
    }
}
