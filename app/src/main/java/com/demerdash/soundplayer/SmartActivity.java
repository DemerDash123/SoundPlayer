package com.demerdash.soundplayer;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.TextView;

import com.demerdash.soundplayer.ai.AiGroups;
import com.demerdash.soundplayer.ai.AiIndex;
import com.demerdash.soundplayer.ai.AiNames;
import com.demerdash.soundplayer.ai.AnalysisService;
import com.demerdash.soundplayer.data.MusicLibrary;
import com.demerdash.soundplayer.model.Song;
import com.demerdash.soundplayer.ui.Row;
import com.demerdash.soundplayer.ui.RowAdapter;
import com.demerdash.soundplayer.ui.ThemeUtil;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/** "Smart playlists (AI)": songs grouped by what the phone heard in them — language, style, mood and sound. */
public final class SmartActivity extends BaseActivity implements RowAdapter.Callback, AiIndex.Listener,
        MusicLibrary.Listener {

    private static final long ID_ANALYZE = 1;
    private static final long ID_SIMILAR = 2;
    private static final long ID_RESET = 3;

    private RowAdapter adapter;
    private ProgressBar progress;
    private TextView subtitle;
    private TextView note;
    private AiIndex index;
    private MusicLibrary library;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private boolean wasRunning;
    private int lastDone = -1;

    private final Runnable poll = new Runnable() {
        @Override
        public void run() {
            boolean r = AnalysisService.running;
            if (r != wasRunning || (r && AnalysisService.done != lastDone)) build();
            handler.postDelayed(this, 1000);
        }
    };

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_smart);
        ThemeUtil.padInsets(findViewById(R.id.smart_top), true, false, false);
        ListView list = findViewById(R.id.smart_list);
        ThemeUtil.padInsets(list, false, true, false);
        progress = findViewById(R.id.smart_progress);
        subtitle = findViewById(R.id.smart_subtitle);
        note = new TextView(this);
        note.setTextColor(ThemeUtil.color(this, R.attr.spTextDim));
        note.setTextSize(14);
        note.setLineSpacing(0, 1.15f);
        note.setPadding(dp(20), dp(8), dp(20), dp(12));
        list.addHeaderView(note, null, false);
        adapter = new RowAdapter(this, this);
        adapter.setShowMore(false);
        list.setAdapter(adapter);
        findViewById(R.id.smart_back).setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                finish();
            }
        });
        index = AiIndex.get(this);
        library = MusicLibrary.get(this);
        index.addListener(this);
        library.addListener(this);
        library.load(false);
        build();
    }

    @Override
    protected void onResume() {
        super.onResume();
        handler.post(poll);
    }

    @Override
    protected void onPause() {
        handler.removeCallbacks(poll);
        super.onPause();
    }

    @Override
    protected void onDestroy() {
        index.removeListener(this);
        library.removeListener(this);
        super.onDestroy();
    }

    @Override
    public void onAiChanged() {
        build();
    }

    @Override
    public void onLibraryChanged() {
        build();
    }

    private String count(int n) {
        return getResources().getQuantityString(R.plurals.songs_count, n, n);
    }

    private void build() {
        boolean running = AnalysisService.running;
        wasRunning = running;
        lastDone = AnalysisService.done;
        List<Song> songs = new ArrayList<>();
        for (Song s : library.songs()) if (!s.isExternal()) songs.add(s);
        int analyzed = index.countAnalyzed(songs);
        int total = songs.size();

        List<Row> rows = new ArrayList<>();
        String status = getString(R.string.ai_status, analyzed, total);
        if (running) {
            String cur = AnalysisService.current;
            rows.add(Row.action(ID_ANALYZE, R.drawable.ic_pause, getString(R.string.ai_pause),
                    status + (cur != null ? " • " + cur : "")));
        } else if (analyzed < total) {
            rows.add(Row.action(ID_ANALYZE, R.drawable.ic_ai,
                    getString(analyzed == 0 ? R.string.ai_analyze : R.string.ai_analyze_new), status));
        } else if (total > 0) {
            rows.add(Row.action(ID_ANALYZE, R.drawable.ic_check, getString(R.string.ai_all_done), status));
        }
        StringBuilder text = new StringBuilder();
        if (analyzed == 0 && !running) text.append(getString(R.string.ai_intro));
        if (AnalysisService.unavailable) text.append(text.length() > 0 ? "\n\n" : "").append(getString(R.string.ai_unavailable));
        else if (AnalysisService.noLanguage) text.append(text.length() > 0 ? "\n\n" : "").append(getString(R.string.ai_no_language));
        note.setText(text);
        note.setVisibility(text.length() > 0 ? View.VISIBLE : View.GONE);
        progress.setVisibility(running ? View.VISIBLE : View.GONE);
        if (running) {
            progress.setMax(Math.max(1, AnalysisService.total));
            progress.setProgress(AnalysisService.done);
        }
        subtitle.setText(R.string.ai_offline);

        Map<String, List<Song>> groups = index.groups(songs);
        section(rows, groups, AiGroups.LANG, R.string.ai_languages);
        section(rows, groups, AiGroups.STYLE, R.string.ai_styles);
        section(rows, groups, AiGroups.MOOD, R.string.ai_moods);
        section(rows, groups, AiGroups.SOUND, R.string.ai_sound);
        rows.add(Row.header(getString(R.string.ai_more_like)));
        rows.add(Row.action(ID_SIMILAR, R.drawable.ic_ai, getString(R.string.ai_similar_title), getString(R.string.ai_similar_hint)));
        if (analyzed > 0 && !running) {
            rows.add(Row.action(ID_RESET, R.drawable.ic_refresh, getString(R.string.ai_reset), null));
        }
        adapter.setRows(rows, false);
    }

    private void section(List<Row> rows, Map<String, List<Song>> groups, String prefix, int title) {
        List<String> keys = new ArrayList<>();
        for (String k : groups.keySet()) if (k.startsWith(prefix)) keys.add(k);
        if (keys.isEmpty()) return;
        final Map<String, List<Song>> g = groups;
        Collections.sort(keys, new Comparator<String>() {
            @Override
            public int compare(String a, String b) {
                int c = g.get(b).size() - g.get(a).size();
                return c != 0 ? c : a.compareTo(b);
            }
        });
        rows.add(Row.header(getString(title)));
        for (String k : keys) {
            Row r = new Row(Row.PLAYLIST, k);
            r.icon = AiNames.icon(k);
            r.title = AiNames.title(this, k);
            r.subtitle = count(g.get(k).size());
            rows.add(r);
        }
    }

    @Override
    public void onRowClick(Row row, int position) {
        if (row.type == Row.PLAYLIST && row.data instanceof String) {
            startActivity(DetailActivity.aiGroup(this, (String) row.data));
            return;
        }
        if (row.type != Row.ACTION) return;
        if (row.id == ID_ANALYZE) {
            if (AnalysisService.running) AnalysisService.stop(this);
            else {
                AnalysisService.start(this);
                handler.postDelayed(new Runnable() {
                    @Override
                    public void run() {
                        build();
                    }
                }, 300);
            }
        } else if (row.id == ID_SIMILAR) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.ai_similar_title)
                    .setMessage(R.string.ai_similar_help)
                    .setPositiveButton(android.R.string.ok, null)
                    .show();
        } else if (row.id == ID_RESET) {
            new AlertDialog.Builder(this)
                    .setTitle(R.string.ai_reset)
                    .setMessage(R.string.ai_reset_confirm)
                    .setPositiveButton(R.string.ai_reset_yes, new DialogInterface.OnClickListener() {
                        @Override
                        public void onClick(DialogInterface dialog, int which) {
                            index.clear();
                        }
                    })
                    .setNegativeButton(R.string.cancel, null)
                    .show();
        }
    }

    @Override
    public void onRowMore(Row row, View anchor, int position) {
    }
}
