package com.demerdash.soundplayer.ai;

import android.content.Context;

import com.demerdash.soundplayer.R;

import java.util.Locale;

/** Display names and icons of AI groups, in the app's language. */
public final class AiNames {

    private AiNames() {
    }

    public static String title(Context c, String key) {
        if (key == null) return "";
        int i = key.indexOf(':');
        String kind = i > 0 ? key.substring(0, i + 1) : "";
        String v = i > 0 ? key.substring(i + 1) : key;
        if (AiGroups.LANG.equals(kind)) return language(c, v);
        int res = res(kind, v);
        return res != 0 ? c.getString(res) : v;
    }

    public static String language(Context c, String code) {
        Locale ui = c.getResources().getConfiguration().getLocales().get(0);
        String name = Locale.forLanguageTag(code).getDisplayLanguage(ui);
        if (name == null || name.length() == 0 || name.equals(code)) return code.toUpperCase(Locale.ROOT);
        return name.substring(0, 1).toUpperCase(ui) + name.substring(1);
    }

    public static int icon(String key) {
        if (key == null) return R.drawable.ic_ai;
        if (key.startsWith(AiGroups.LANG)) return R.drawable.ic_language;
        if (key.startsWith(AiGroups.MOOD)) return R.drawable.ic_mood;
        if (key.startsWith(AiGroups.SOUND)) return key.endsWith("instrumental") ? R.drawable.ic_music_note : R.drawable.ic_volume;
        return R.drawable.ic_ai;
    }

    private static int res(String kind, String v) {
        if (AiGroups.STYLE.equals(kind)) {
            switch (v) {
                case "pop": return R.string.ai_style_pop;
                case "middle_eastern": return R.string.ai_style_middle_eastern;
                case "hiphop": return R.string.ai_style_hiphop;
                case "rock": return R.string.ai_style_rock;
                case "rnb": return R.string.ai_style_rnb;
                case "electronic": return R.string.ai_style_electronic;
                case "classical": return R.string.ai_style_classical;
                case "jazz": return R.string.ai_style_jazz;
                case "latin": return R.string.ai_style_latin;
                case "folk": return R.string.ai_style_folk;
                case "african": return R.string.ai_style_african;
                case "asian": return R.string.ai_style_asian;
                case "religious": return R.string.ai_style_religious;
                case "reggae": return R.string.ai_style_reggae;
                case "ambient": return R.string.ai_style_ambient;
                case "kids": return R.string.ai_style_kids;
                default: return 0;
            }
        }
        if (AiGroups.MOOD.equals(kind)) {
            switch (v) {
                case "happy": return R.string.ai_mood_happy;
                case "sad": return R.string.ai_mood_sad;
                case "tender": return R.string.ai_mood_tender;
                case "exciting": return R.string.ai_mood_exciting;
                case "angry": return R.string.ai_mood_angry;
                default: return 0;
            }
        }
        if (AiGroups.SOUND.equals(kind)) {
            switch (v) {
                case "instrumental": return R.string.ai_sound_instrumental;
                case "vocals": return R.string.ai_sound_vocals;
                case "speech": return R.string.ai_sound_speech;
                default: return 0;
            }
        }
        return 0;
    }
}
