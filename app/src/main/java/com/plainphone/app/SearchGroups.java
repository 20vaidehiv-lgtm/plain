package com.plainphone.app;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** The source-independent half of a search: filtering, ranking and the order the groups appear in. */
final class SearchGroups {

    /** Where each kind's raw results come from. */
    interface Source {
        List<SearchResult> results(SearchResult.Kind kind);
    }

    /** Applied to a kind's results before ranking (the pick history in the app). */
    interface Boost {
        void apply(List<SearchResult> results);
    }

    private SearchGroups() {}

    /**
     * Ask every wanted source, drop what the query rules out, pull the best matches to the front and
     * return the non-empty groups in display order (Best match first), each sorted by score.
     */
    static Map<SearchResult.Kind, List<SearchResult>> build(ParsedQuery parsed, Source source, Boost boost) {
        Map<SearchResult.Kind, List<SearchResult>> groups = new EnumMap<>(SearchResult.Kind.class);
        for (SearchResult.Kind kind : SearchResult.Kind.values()) {
            if (kind == SearchResult.Kind.BEST || !parsed.wants(kind)) continue;
            List<SearchResult> results = new ArrayList<>(source.results(kind));
            dropFiltered(parsed, results);
            boost.apply(results);
            for (SearchResult r : results) {
                if (r.style == SearchResult.Style.BEST) r.style = SearchResult.Style.PLAIN;   // rows are reused between renders
            }
            groups.put(kind, results);
        }
        List<SearchResult> best = BestMatch.pick(groups);
        for (SearchResult r : best) r.style = SearchResult.Style.BEST;

        Map<SearchResult.Kind, List<SearchResult>> ordered = new LinkedHashMap<>();
        put(ordered, SearchResult.Kind.BEST, best);
        for (SearchResult.Kind kind : SearchResult.Kind.values()) put(ordered, kind, groups.get(kind));
        return ordered;
    }

    private static void put(Map<SearchResult.Kind, List<SearchResult>> into, SearchResult.Kind kind,
                            List<SearchResult> results) {
        if (results == null || results.isEmpty()) return;
        sortByScore(results);
        into.put(kind, results);
    }

    /** Best (lowest) score first; ties keep the order the source gave them. */
    static void sortByScore(List<SearchResult> results) {
        Collections.sort(results, new Comparator<SearchResult>() {
            @Override
            public int compare(SearchResult a, SearchResult b) {
                return Integer.compare(a.score, b.score);
            }
        });
    }

    /** Leave out results the query's minus words or date filter rule out. */
    static void dropFiltered(ParsedQuery parsed, List<SearchResult> results) {
        if (parsed.excluded.isEmpty() && parsed.since <= 0) return;
        for (Iterator<SearchResult> it = results.iterator(); it.hasNext(); ) {
            SearchResult r = it.next();
            String text = TextMatch.fold(r.title + " " + (r.subtitle == null ? "" : r.subtitle));
            boolean tooOld = r.payload instanceof Note && !parsed.acceptsTime(((Note) r.payload).updatedAt);
            if (parsed.rejects(text) || tooOld) it.remove();
        }
    }
}
