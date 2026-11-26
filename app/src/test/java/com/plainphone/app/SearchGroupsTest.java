package com.plainphone.app;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

public class SearchGroupsTest {

    private static SearchResult r(SearchResult.Kind kind, String title, int score) {
        return new SearchResult(kind, title, null, score, () -> {});
    }

    private static Map<SearchResult.Kind, List<SearchResult>> build(String typed, SearchResult... all) {
        return SearchGroups.build(QueryParser.parse(typed), kind -> {
            List<SearchResult> out = new ArrayList<>();
            for (SearchResult x : all) if (x.kind == kind) out.add(x);
            return out;
        }, results -> {});
    }

    private static List<String> titles(List<SearchResult> results) {
        List<String> out = new ArrayList<>();
        if (results != null) for (SearchResult x : results) out.add(x.title);
        return out;
    }

    @Test
    public void groupsComeBestFirstThenInKindOrderAndEmptyOnesAreLeftOut() {
        Map<SearchResult.Kind, List<SearchResult>> g = build("cal",
                r(SearchResult.Kind.NOTE, "cal one", 2), r(SearchResult.Kind.NOTE, "cal two", 3),
                r(SearchResult.Kind.APP, "Calendar", 1), r(SearchResult.Kind.APP, "Calculator", 2));
        List<SearchResult.Kind> order = new ArrayList<>(g.keySet());
        assertEquals(SearchResult.Kind.BEST, order.get(0));
        assertEquals(Arrays.asList(SearchResult.Kind.BEST, SearchResult.Kind.APP, SearchResult.Kind.NOTE), order);
    }

    @Test
    public void eachGroupIsSortedByScoreAndTiesKeepSourceOrder() {
        List<SearchResult> list = new ArrayList<>(Arrays.asList(
                r(SearchResult.Kind.APP, "c", 3), r(SearchResult.Kind.APP, "a", 1),
                r(SearchResult.Kind.APP, "b1", 2), r(SearchResult.Kind.APP, "b2", 2)));
        SearchGroups.sortByScore(list);
        assertEquals(Arrays.asList("a", "b1", "b2", "c"), titles(list));
    }

    @Test
    public void minusWordsRemoveResults() {
        List<SearchResult> list = new ArrayList<>(Arrays.asList(
                r(SearchResult.Kind.APP, "Calendar", 1), r(SearchResult.Kind.APP, "Calculator", 1)));
        SearchGroups.dropFiltered(QueryParser.parse("cal -calculator"), list);
        assertEquals(Arrays.asList("Calendar"), titles(list));
    }

    @Test
    public void aKindOperatorAsksOnlyThatSource() {
        Map<SearchResult.Kind, List<SearchResult>> g = build("note: cal",
                r(SearchResult.Kind.APP, "Calendar", 1), r(SearchResult.Kind.NOTE, "cal plan", 1));
        assertEquals(false, g.containsKey(SearchResult.Kind.APP));
    }
}
