package com.plainphone.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** The indexed word lookup must answer exactly what the plain scan over the same lists answered. */
public class SpellCheckerIndexTest {

    private static final Map<String, List<String>> LISTS = new HashMap<>();

    private static List<String> words(String lang) {
        return LISTS.computeIfAbsent(lang, l -> {
            try {
                return Files.readAllLines(new File("src/main/assets/kb/words_" + l + ".txt").toPath(),
                        StandardCharsets.UTF_8);
            } catch (Exception e) {
                throw new RuntimeException(e);
            }
        });
    }

    private static String flat(List<SpellChecker.Hit> hits) {
        StringBuilder out = new StringBuilder();
        for (SpellChecker.Hit h : hits) {
            out.append(h.word).append('/').append(h.lang).append('/').append(h.dist).append('/').append(h.rank).append(' ');
        }
        return out.toString();
    }

    private static String flatReference(List<ReferenceSpell.Hit> hits) {
        StringBuilder out = new StringBuilder();
        for (ReferenceSpell.Hit h : hits) {
            out.append(h.word).append('/').append(h.lang).append('/').append(h.dist).append('/').append(h.rank).append(' ');
        }
        return out.toString();
    }

    private static List<String> queries(List<String> source, Random random) {
        List<String> out = new ArrayList<>();
        String letters = "abcdefghijklmnopqrstuvwxyzàáâãèéêìíòóôõùúýăđơư";
        for (int i = 0; i < source.size(); i += 97) {
            String w = source.get(i);
            for (int n = 1; n <= w.length(); n++) out.add(w.substring(0, n));
            if (w.length() > 2) {
                int k = random.nextInt(w.length());
                out.add(w.substring(0, k) + w.substring(k + 1));                                   // a letter missing
                out.add(w.substring(0, k) + letters.charAt(random.nextInt(letters.length())) + w.substring(k)); // an extra one
                out.add(w.substring(0, k) + letters.charAt(random.nextInt(letters.length())) + w.substring(Math.min(w.length(), k + 1)));
                if (k + 1 < w.length()) out.add(w.substring(0, k) + w.charAt(k + 1) + w.charAt(k) + w.substring(k + 2));
            }
            out.add(w.toUpperCase());
            out.add(SpellChecker.strip(w));
        }
        StringBuilder gib = new StringBuilder();
        for (int i = 0; i < 60; i++) {
            gib.setLength(0);
            for (int n = 1 + random.nextInt(9); n > 0; n--) gib.append(letters.charAt(random.nextInt(letters.length())));
            out.add(gib.toString());
        }
        out.addAll(Arrays.asList("ueber", "grosse", "schon", "nguoi", "ngu", "d", "dd", "xin chao".substring(0, 3), "'", "it's", "l'a"));
        return out;
    }

    private void same(String primary, String... mix) {
        SpellChecker fast = new SpellChecker(SpellCheckerIndexTest::words);
        fast.setLanguages(primary, Arrays.asList(mix));
        ReferenceSpell slow = new ReferenceSpell(SpellCheckerIndexTest::words);
        slow.setLanguages(primary, Arrays.asList(mix));
        Random random = new Random(7);
        int checked = 0;
        for (String q : queries(words(primary), random)) {
            if (q.isEmpty()) continue;
            assertEquals("prefix " + q, flatReference(slow.prefix(q, 12)), flat(fast.prefix(q, 12)));
            assertEquals("prefix 5 " + q, flatReference(slow.prefix(q, 5)), flat(fast.prefix(q, 5)));
            assertEquals("suggest " + q, flatReference(slow.suggest(q, 8)), flat(fast.suggest(q, 8)));
            assertEquals("known " + q, slow.known(q), fast.known(q));
            SpellChecker.Hit a = fast.autoFix(q);
            ReferenceSpell.Hit b = slow.autoFix(q);
            assertEquals("autoFix " + q, b == null ? "-" : b.word + b.dist + b.rank, a == null ? "-" : a.word + a.dist + a.rank);
            checked++;
        }
        assertTrue(checked > 1000);
    }

    @Test
    public void vietnameseWithEnglishAndGerman() {
        same("vi", "en", "de");
    }

    @Test
    public void englishWithVietnamese() {
        same("en", "vi");
    }

    @Test
    public void germanAlone() {
        same("de");
    }

    @Test
    public void russianAndFrench() {
        same("ru", "fr");
    }

    @Test
    public void preloadedListsAreReady() {
        SpellChecker sc = new SpellChecker(SpellCheckerIndexTest::words);
        assertTrue(!sc.ready("en"));
        sc.preload(Arrays.asList("en", "vi"));
        assertTrue(sc.ready("en") && sc.ready("vi") && !sc.ready("de"));
    }
}
