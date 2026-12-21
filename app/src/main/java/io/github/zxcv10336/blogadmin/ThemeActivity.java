package io.github.zxcv10336.blogadmin;

import android.os.Bundle;

import com.google.android.material.appbar.MaterialToolbar;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.ThemeFragment;

public class ThemeActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_host);
        padTop(findViewById(R.id.toolbar));

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle("主题");
        toolbar.setNavigationOnClickListener(v -> finish());

        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .add(R.id.host, new ThemeFragment())
                    .commit();
        }
    }
}
