package ru.local.lentacashback;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.Context;
import android.content.SharedPreferences;
import android.widget.Button;
import android.widget.LinearLayout;

final class StoreSelection {
    static final String PREFERENCES = "store_selection_v1";
    private static final String[] IDS = {"auchan", "lenta", "magnit", "perekrestok", "pyaterochka"};
    private static final String[] NAMES = {"Ашан", "Лента", "Магнит", "Перекрёсток", "Пятёрочка"};
    private StoreSelection() {}

    static boolean enabled(Context context, String id) {
        if ("perekrestok".equals(id) && android.os.Build.VERSION.SDK_INT < 28) return false;
        return context.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).getBoolean(id, true);
    }

    static void addButton(Activity activity, LinearLayout parent, Runnable changed) {
        Button button = new Button(activity);
        button.setText("Выбрать магазины");
        button.setAllCaps(false);
        button.setOnClickListener(v -> {
            int count = android.os.Build.VERSION.SDK_INT >= 28 ? IDS.length : IDS.length - 1;
            String[] ids = count == IDS.length ? IDS : new String[]{"auchan", "lenta", "magnit", "pyaterochka"};
            String[] names = count == IDS.length ? NAMES : new String[]{"Ашан", "Лента", "Магнит", "Пятёрочка"};
            boolean[] checked = new boolean[count];
            for (int i = 0; i < count; i++) checked[i] = enabled(activity, ids[i]);
            new AlertDialog.Builder(activity)
                    .setTitle("Магазины на главном экране")
                    .setMultiChoiceItems(names, checked, (dialog, which, selected) -> checked[which] = selected)
                    .setNegativeButton("Отмена", null)
                    .setPositiveButton("Сохранить", (dialog, which) -> {
                        SharedPreferences.Editor editor = activity.getSharedPreferences(PREFERENCES, Context.MODE_PRIVATE).edit();
                        for (int i = 0; i < count; i++) editor.putBoolean(ids[i], checked[i]);
                        editor.apply();
                        changed.run();
                    }).show();
        });
        parent.addView(button, new LinearLayout.LayoutParams(-1, LinearLayout.LayoutParams.WRAP_CONTENT));
    }
}
