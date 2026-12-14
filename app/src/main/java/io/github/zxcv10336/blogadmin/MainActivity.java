package io.github.zxcv10336.blogadmin;

import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.widget.ImageButton;
import android.widget.TextView;

import com.google.android.material.floatingactionbutton.ExtendedFloatingActionButton;

import io.github.zxcv10336.blogadmin.ui.BaseActivity;
import io.github.zxcv10336.blogadmin.ui.PostsFragment;
import io.github.zxcv10336.blogadmin.ui.SettingsActivity;

public class MainActivity extends BaseActivity {

    public interface Refreshable {
        void refresh();
    }

    private PostsFragment postsFragment;
    private Refreshable current;
    private ExtendedFloatingActionButton fab;
    private TextView headerSite;
    private boolean prompted = false;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_main);

        View header = findViewById(R.id.header);
        padTop(header);

        headerSite = findViewById(R.id.header_site);
        headerSite.setText(hostOf(Prefs.get(this).site()));

        TextView hero = findViewById(R.id.hero_name);
        hero.setTypeface(androidx.core.content.res.ResourcesCompat.getFont(this, R.font.long_cang));

        ImageButton refresh = findViewById(R.id.btn_refresh);
        ImageButton settings = findViewById(R.id.btn_settings);
        ImageButton comments = findViewById(R.id.btn_comments);
        comments.setOnClickListener(v -> startActivity(new Intent(this, CommentsAdminActivity.class)));
        refresh.setOnClickListener(v -> {
            if (current != null) current.refresh();
        });
        settings.setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));

        postsFragment = new PostsFragment();
        current = postsFragment;

        getSupportFragmentManager().beginTransaction()
                .add(R.id.container, postsFragment)
                .commit();

        fab = findViewById(R.id.fab);
        fab.setOnClickListener(v -> startActivity(new Intent(this, EditActivity.class)));

        UpdateManager.checkOnLaunch(this);
    }

    @Override
    protected void onResume() {
        super.onResume();
        headerSite.setText(hostOf(Prefs.get(this).site()));
        if (!Prefs.get(this).configured() && !prompted) {
            prompted = true;
            Intent i = new Intent(this, SettingsActivity.class);
            i.putExtra("first_run", true);
            startActivity(i);
        }
    }

    private String hostOf(String site) {
        return site.replace("https://", "").replace("http://", "");
    }

    public void openPost(Post post) {
        Intent i = new Intent(this, ReadActivity.class);
        i.putExtra("path", post.path);
        i.putExtra("title", post.title);
        i.putExtra("date", post.date);
        startActivity(i);
    }

    public void editPost(Post post) {
        Intent i = new Intent(this, EditActivity.class);
        i.putExtra("path", post.path);
        startActivity(i);
    }
}
