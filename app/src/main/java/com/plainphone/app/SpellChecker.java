package com.plainphone.app;

import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Word lookup for suggestions and spell check, over frequency-ordered word lists (most common
 * first) of the typing language plus any mixed-in languages. Matching ignores accents and also
 * accepts the ASCII spelling of German umlauts ("ueber" finds "über"). Pure Java, so it is unit-tested.
 */
final class SpellChecker {

    /** Where the word lists come from; {@code words(lang)} is most common first. */
    interface Source {
        List<String> words(String lang);
    }

    static final class Hit {
        final String word, lang;
        final int dist;     // 0 = same word up to accents / umlaut spelling, 1.. = edits away
        final int rank;     // position in its language's list (lower = more common)

        Hit(String word, String lang, int dist, int rank) {
            this.word = word;
            this.lang = lang;
            this.dist = dist;
            this.rank = rank;
        }
    }

    /** A growing list of ints, for building the indexes without boxing. */
    private static final class Ints {
        int[] a = new int[8];
        int n;

        void add(int v) {
            if (n == a.length) a = java.util.Arrays.copyOf(a, n * 2);
            a[n++] = v;
        }

        int[] toArray() {
            return java.util.Arrays.copyOf(a, n);
        }
    }

    private static final class Dict {
        final String lang;
        final String[] words, plain, trl;
        final Set<String> set = new HashSet<>();
        /** Words (lowest rank first) whose plain or transliterated spelling starts with a letter. */
        final Map<Character, int[]> startingWith = new HashMap<>();
        /** Words by length, lowest rank first. */
        final int[][] ofLength;
        /** Which letters each word has (see {@link #lettersOf}), to rule out far words without comparing them. */
        final long[] letters;
        /** Words by plain or transliterated spelling, lowest rank first. */
        final Map<String, int[]> spelled = new HashMap<>();

        Dict(String lang, List<String> list) {
            this.lang = lang;
            words = list.toArray(new String[0]);
            plain = new String[words.length];
            trl = new String[words.length];
            letters = new long[words.length];
            Map<Character, Ints> first = new HashMap<>();
            Map<String, Ints> spell = new HashMap<>();
            List<Ints> lengths = new ArrayList<>();
            for (int i = 0; i < words.length; i++) {
                set.add(words[i]);
                plain[i] = strip(words[i]);
                trl[i] = translit(words[i]);
                letters[i] = lettersOf(words[i]);
                if (!plain[i].isEmpty()) put(first, plain[i].charAt(0), i);
                if (!trl[i].isEmpty() && (plain[i].isEmpty() || trl[i].charAt(0) != plain[i].charAt(0))) {
                    put(first, trl[i].charAt(0), i);
                }
                put(spell, plain[i], i);
                if (!trl[i].equals(plain[i])) put(spell, trl[i], i);
                int len = words[i].length();
                while (lengths.size() <= len) lengths.add(new Ints());
                lengths.get(len).add(i);
            }
            for (Map.Entry<Character, Ints> e : first.entrySet()) startingWith.put(e.getKey(), e.getValue().toArray());
            for (Map.Entry<String, Ints> e : spell.entrySet()) spelled.put(e.getKey(), e.getValue().toArray());
            ofLength = new int[lengths.size()][];
            for (int i = 0; i < ofLength.length; i++) ofLength[i] = lengths.get(i).toArray();
        }

        private static <K> void put(Map<K, Ints> into, K key, int i) {
            Ints list = into.get(key);
            if (list == null) {
                list = new Ints();
                into.put(key, list);
            }
            list.add(i);
        }

        /** The words spelled like {@code stripped} up to accents, or null when there are none. */
        java.util.BitSet sameSpelling(String stripped) {
            int[] same = spelled.get(stripped);
            if (same == null) return null;
            java.util.BitSet out = new java.util.BitSet(words.length);
            for (int i : same) out.set(i);
            return out;
        }

        /**
         * The words a typed word could be mistaken for, in rank order: those spelled the same up to
         * accents, and those within {@code lim} letters in length. Every other word is too far away.
         */
        java.util.BitSet near(java.util.BitSet same, int length, int lim) {
            java.util.BitSet out = new java.util.BitSet(words.length);
            if (same != null) out.or(same);
            for (int len = Math.max(0, length - lim); len <= length + lim && len < ofLength.length; len++) {
                for (int i : ofLength[len]) out.set(i);
            }
            return out;
        }
    }

    private final Source source;
    private final Map<String, Dict> loaded = new HashMap<>();
    private final Set<String> ignored = new HashSet<>();
    private List<Dict> active = new ArrayList<>();

    SpellChecker(Source source) {
        this.source = source;
    }

    /** Use the word lists of {@code primary} first, then of each language in {@code mix}. */
    void setLanguages(String primary, List<String> mix) {
        List<Dict> next = new ArrayList<>();
        next.add(dict(primary));
        for (String m : mix) if (!m.equals(primary)) next.add(dict(m));
        active = next;
    }

    /**
     * Reads the word lists of {@code langs} in advance, so that {@link #setLanguages} does not have to.
     * Building them takes a while: call from a background thread.
     */
    void preload(java.util.Collection<String> langs) {
        for (String lang : langs) dict(lang);
    }

    /** Whether {@link #setLanguages} will find these word lists ready. */
    synchronized boolean ready(String lang) {
        return loaded.containsKey(lang);
    }

    private synchronized Dict dict(String lang) {
        Dict d = loaded.get(lang);
        if (d == null) {
            List<String> w = source.words(lang);
            d = new Dict(lang, w == null ? Collections.<String>emptyList() : w);
            loaded.put(lang, d);
        }
        return d;
    }

    void ignore(String word) {
        ignored.add(norm(word));
    }

    static String norm(String w) {
        return w.toLowerCase(Locale.ROOT).replace('’', '\'');
    }

    /** True for a word that should not be flagged: known, ignored, a number, a lone letter. */
    boolean known(String word) {
        String w = norm(word);
        if (w.length() < 2 || ignored.contains(w)) return true;
        for (int i = 0; i < w.length(); i++) {
            if (Character.isDigit(w.charAt(i))) return true;
        }
        for (Dict d : active) if (d.set.contains(w)) return true;
        return false;
    }

    /** Words that complete what was typed so far, most common first. */
    List<Hit> prefix(String typed, int max) {
        String sw = strip(typed);
        List<Hit> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Dict d : active) {
            // Only the words that start with the same letter can complete it.
            int[] pool = sw.isEmpty() ? null : d.startingWith.get(sw.charAt(0));
            if (!sw.isEmpty() && pool == null) continue;
            int n = pool == null ? d.words.length : pool.length;
            for (int k = 0; k < n && out.size() < max; k++) {
                int i = pool == null ? k : pool[k];
                if (!(d.plain[i].startsWith(sw) || d.trl[i].startsWith(sw))) continue;
                if (d.plain[i].equals(sw)) continue;
                if (seen.add(d.words[i])) out.add(new Hit(d.words[i], d.lang, 0, i));
            }
        }
        return out;
    }

    /** Likely intended words for an unknown word: accent / umlaut restores first, then near edits. */
    List<Hit> suggest(String typed, int max) {
        String lc = norm(typed), sw = strip(lc);
        int lim = lc.length() >= 7 ? 2 : 1;
        long mine = lettersOf(lc);
        List<Hit> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for (Dict d : active) {
            java.util.BitSet same = d.sameSpelling(sw);
            java.util.BitSet near = d.near(same, lc.length(), lim);
            for (int i = near.nextSetBit(0); i >= 0; i = near.nextSetBit(i + 1)) {
                int dist;
                String w;
                if (same != null && same.get(i)) {
                    w = d.words[i];
                    if (w.equals(lc)) continue;
                    dist = 0;
                } else {
                    // Cheapest tests first, and on data that sits together: only what passes them is read.
                    if (Long.bitCount(mine ^ d.letters[i]) > 2 * lim) continue;   // too many letters differ for that few edits
                    w = d.words[i];
                    if (Math.abs(w.length() - lc.length()) > lim) continue;
                    if (lim == 1 && lc.length() > 2 && lc.charAt(0) != w.charAt(0)
                            && lc.charAt(lc.length() - 1) != w.charAt(w.length() - 1)) {
                        continue;   // one edit cannot change both ends of a word
                    }
                    dist = osa(lc, w, lim);
                }
                if (dist <= lim && seen.add(w)) out.add(new Hit(w, d.lang, dist, i));
            }
        }
        Collections.sort(out, (a, b) -> a.dist != b.dist ? a.dist - b.dist : a.rank - b.rank);
        return out.size() > max ? new ArrayList<>(out.subList(0, max)) : out;
    }

    /**
     * The one word an auto-correct may swap in, or null: an accent / umlaut restore, or a single
     * edit that is clearly the likelier word.
     */
    Hit autoFix(String typed) {
        return autoFix(typed, w -> 0);
    }

    /** As {@link #autoFix(String)}; {@code context} scores how well a word follows what came before (0 = unknown). */
    Hit autoFix(String typed, java.util.function.ToDoubleFunction<String> context) {
        if (known(typed) || typed.length() < 3) return null;
        List<Hit> s = suggest(typed, 6);
        if (s.isEmpty()) return null;
        Collections.sort(s, (a, b) -> {
            if (a.dist != b.dist) return a.dist - b.dist;
            return Double.compare(context.applyAsDouble(b.word), context.applyAsDouble(a.word));
        });
        Hit best = s.get(0);
        if (best.dist == 0) return best;
        if (best.dist > 1) return null;
        if (s.size() == 1) return best;
        Hit second = s.get(1);
        if (second.dist > 1) return best;
        // two one-edit candidates: take the one the sentence points to, else the clearly commoner one
        double cb = context.applyAsDouble(best.word), cs = context.applyAsDouble(second.word);
        if (cb > 0 && cb > cs * 2) return best;
        return best.rank * 4 < second.rank ? best : null;
    }

    /**
     * A bit per letter the word has (letters sharing a bit only make it less selective). One edit
     * changes at most two bits, so words whose masks differ in more than twice the allowed edits are
     * too far away, which costs one operation to find out instead of a table of them.
     */
    static long lettersOf(String w) {
        long mask = 0;
        for (int i = 0; i < w.length(); i++) mask |= 1L << (w.charAt(i) & 63);
        return mask;
    }

    /** Scratch table for {@link #osa}: no allocation per word. Used from one thread only. */
    private static final int[][] BUF = new int[40][40];

    // ---------------------------------------------------------------- string helpers

    /** Lower case without accents (đ counts as d). */
    static String strip(String w) {
        String n = Normalizer.normalize(w.toLowerCase(Locale.ROOT), Normalizer.Form.NFD);
        StringBuilder sb = new StringBuilder(n.length());
        for (int i = 0; i < n.length(); i++) {
            char c = n.charAt(i);
            if (Character.getType(c) == Character.NON_SPACING_MARK) continue;
            sb.append(c == 'đ' ? 'd' : c);
        }
        return sb.toString();
    }

    /** Like {@link #strip} but German umlauts and ß become their two-letter spellings. */
    static String translit(String w) {
        String lc = w.toLowerCase(Locale.ROOT).replace("ä", "ae").replace("ö", "oe").replace("ü", "ue").replace("ß", "ss");
        return strip(lc);
    }

    /** Edit distance with transpositions, giving up (returns limit + 1) when it is over {@code limit}. */
    static int osa(String a, String b, int limit) {
        int m = a.length(), n = b.length();
        if (Math.abs(m - n) > limit) return limit + 1;
        int[][] d = m < BUF.length && n < BUF.length ? BUF : new int[m + 1][n + 1];
        for (int i = 0; i <= m; i++) d[i][0] = i;
        for (int j = 0; j <= n; j++) d[0][j] = j;
        for (int i = 1; i <= m; i++) {
            int rowMin = Integer.MAX_VALUE;
            for (int j = 1; j <= n; j++) {
                int c = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                int v = Math.min(Math.min(d[i - 1][j] + 1, d[i][j - 1] + 1), d[i - 1][j - 1] + c);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    v = Math.min(v, d[i - 2][j - 2] + 1);
                }
                d[i][j] = v;
                rowMin = Math.min(rowMin, v);
            }
            if (rowMin > limit) return limit + 1;
        }
        return d[m][n];
    }
}
