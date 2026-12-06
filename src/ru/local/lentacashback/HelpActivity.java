package ru.local.lentacashback;

import android.app.Activity;
import android.os.Bundle;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

public final class HelpActivity extends Activity {
    private final List<Section> sections = new ArrayList<>();
    private TextView count;
    private String query = "";
    private boolean expanded;
    private static final class Section {
        String title, body;
        LinearLayout root;
        Button button;
        TextView text;
        boolean open;
    }
    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        LinearLayout root = AppUi.page(this);
        AppUi.text(this, root, "Инструкция по работе", 25);
        AppUi.button(this, root, "Назад", this::finish);
        AppUi.text(this, root, "Полное руководство доступно без интернета. Нажмите раздел, чтобы раскрыть его, или найдите нужное слово.", 15);
        EditText search = new EditText(this);
        search.setSingleLine(true);
        search.setHint("Поиск: вход, чеки, категории…");
        search.setContentDescription("Поиск по инструкции");
        root.addView(search, new LinearLayout.LayoutParams(-1, -2));
        Button all = AppUi.button(this, root, "Раскрыть все разделы", () -> {});
        all.setOnClickListener(v -> {
            expanded = !expanded;
            for (Section s : sections) s.open = expanded;
            all.setText(expanded ? "Свернуть все разделы" : "Раскрыть все разделы");
            filter();
        });
        count = AppUi.text(this, root, "", 14);
        String[] parts = AppUi.raw(this, "user_guide").replace("\r\n", "\n").split("\n## ");
        AppUi.text(this, root, parts[0].trim(), 14);
        for (int i = 1; i < parts.length; i++) {
            int line = parts[i].indexOf('\n');
            if (line < 0) continue;
            Section s = new Section();
            s.title = parts[i].substring(0, line).trim();
            s.body = parts[i].substring(line + 1).trim();
            s.root = new LinearLayout(this);
            s.root.setOrientation(LinearLayout.VERTICAL);
            root.addView(s.root);
            s.button = AppUi.button(this, s.root, s.title, () -> {
                s.open = !s.open;
                show(s);
            });
            s.text = AppUi.text(this, s.root, s.body, 16);
            s.text.setTextIsSelectable(true);
            sections.add(s);
        }
        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            public void onTextChanged(CharSequence s, int start, int before, int count) {
                query = normalize(s.toString().trim());
                filter();
            }
            public void afterTextChanged(Editable s) {}
        });
        AppUi.button(this, root, "Написать в поддержку", () -> AppUi.openExternal(this,
                android.net.Uri.parse("mailto:" + AppUi.SUPPORT + "?subject=" + android.net.Uri.encode("Кэшбэк - умный выбор — инструкция"))));
        filter();
    }
    private static String normalize(String value) {
        return value.toLowerCase(new Locale("ru", "RU")).replace('ё', 'е');
    }
    private void filter() {
        int visible = 0;
        for (Section s : sections) {
            boolean match = query.isEmpty() || normalize(s.title + "\n" + s.body).contains(query);
            s.root.setVisibility(match ? View.VISIBLE : View.GONE);
            if (match) visible++;
            show(s);
        }
        count.setText(visible == 0 ? "Ничего не найдено. Попробуйте другое слово." : "Разделов: " + visible + " из " + sections.size());
    }
    private void show(Section s) {
        boolean open = s.open || !query.isEmpty();
        s.text.setVisibility(open ? View.VISIBLE : View.GONE);
        s.button.setText((open ? "− " : "+ ") + s.title);
    }
}
