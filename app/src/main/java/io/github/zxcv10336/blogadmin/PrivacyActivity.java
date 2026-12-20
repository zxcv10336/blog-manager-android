package io.github.zxcv10336.blogadmin;

import android.os.Bundle;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.widget.SwitchCompat;

import com.google.android.material.appbar.MaterialToolbar;

import org.json.JSONObject;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;

/**
 * 隐私设置：主页那几栏给不给别人看。
 * 开关一拨就往后端写一次，不设「保存」按钮，免得拨完忘了按。
 */
public class PrivacyActivity extends BaseActivity {

    private SwitchCompat swForwards;
    private SwitchCompat swLikes;
    private SwitchCompat swFavs;
    private SwitchCompat swComments;
    private TextView state;
    private boolean syncing;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_privacy);

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        padTop(toolbar);
        toolbar.setNavigationOnClickListener(v -> finish());

        swForwards = findViewById(R.id.pv_forwards);
        swLikes = findViewById(R.id.pv_likes);
        swFavs = findViewById(R.id.pv_favs);
        swComments = findViewById(R.id.pv_comments);
        state = findViewById(R.id.pv_state);

        bind(swForwards, "showForwards");
        bind(swLikes, "showLikes");
        bind(swFavs, "showFavs");
        bind(swComments, "showComments");

        load();
    }

    private void load() {
        if (!Account.loggedIn()) {
            state.setText("登录后才能设置隐私");
            setAll(false);
            return;
        }
        state.setText("读取中…");
        Comments.getPrivacy(new Comments.PrivacyCb() {
            @Override public void ok(JSONObject d) {
                state.setText("");
                syncing = true;
                swForwards.setChecked(d.optBoolean("showForwards", true));
                swLikes.setChecked(d.optBoolean("showLikes", true));
                swFavs.setChecked(d.optBoolean("showFavs", true));
                swComments.setChecked(d.optBoolean("showComments", true));
                syncing = false;
            }

            @Override public void fail(String message) {
                state.setText("读取失败：" + message);
            }
        });
    }

    private void setAll(boolean on) {
        syncing = true;
        swForwards.setChecked(on);
        swLikes.setChecked(on);
        swFavs.setChecked(on);
        swComments.setChecked(on);
        syncing = false;
    }

    private void bind(SwitchCompat sw, String key) {
        sw.setOnCheckedChangeListener((b, on) -> {
            if (syncing) return;
            if (!Account.loggedIn()) {
                Toast.makeText(this, "登录后才能设置", Toast.LENGTH_SHORT).show();
                syncing = true;
                sw.setChecked(!on);
                syncing = false;
                return;
            }
            JSONObject set = new JSONObject();
            try {
                set.put(key, on);
            } catch (Exception ignored) {
            }
            state.setText("保存中…");
            Comments.setPrivacy(set, new Comments.PrivacyCb() {
                @Override public void ok(JSONObject d) {
                    state.setText("");
                }

                @Override public void fail(String message) {
                    state.setText("保存失败：" + message);
                    syncing = true;
                    sw.setChecked(!on);
                    syncing = false;
                }
            });
        });
    }
}
