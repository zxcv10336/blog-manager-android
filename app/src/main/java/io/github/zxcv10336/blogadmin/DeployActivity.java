package io.github.zxcv10336.blogadmin;

import android.os.Bundle;

import com.google.android.material.appbar.MaterialToolbar;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.DeployFragment;

public class DeployActivity extends BaseActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_host);

        // 部署要动仓库和令牌，编辑与读者都进不来
        if (!Account.canManageSite()) {
            android.widget.Toast.makeText(this, "只有博主能部署", android.widget.Toast.LENGTH_SHORT).show();
            finish();
            return;
        }
        padTop(findViewById(R.id.toolbar));

        MaterialToolbar toolbar = findViewById(R.id.toolbar);
        toolbar.setTitle("GitHub 控制台");
        toolbar.setNavigationOnClickListener(v -> finish());

        if (savedInstanceState == null) {
            getSupportFragmentManager().beginTransaction()
                    .add(R.id.host, new DeployFragment())
                    .commit();
        }
    }
}
