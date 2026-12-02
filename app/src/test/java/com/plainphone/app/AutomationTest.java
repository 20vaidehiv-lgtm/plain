package com.plainphone.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class AutomationTest {

    private static AutoScript.Step step(AutoScript.Kind kind, String app, String id, String label, String value) {
        AutoScript.Step s = new AutoScript.Step(kind, app);
        s.target.id = id;
        s.target.label = label;
        s.target.x = 100;
        s.target.y = 100;
        s.value = value;
        return s;
    }

    private static AutoMatcher.Seen seen(String id, String label, boolean editable, int y) {
        AutoMatcher.Seen s = new AutoMatcher.Seen();
        s.id = id;
        s.label = label;
        s.editable = editable;
        s.x = 100;
        s.y = y;
        return s;
    }

    private static Map<String, String> values(String... pairs) {
        Map<String, String> m = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) m.put(pairs[i], pairs[i + 1]);
        return m;
    }

    @Test
    public void recordingStartsTheAppOnceAndJoinsKeystrokes() {
        AutoRecorder r = new AutoRecorder(new AutoScript("1", "s"));
        r.tap(step(AutoScript.Kind.TAP, "chat", "search", "Search", ""), 1000);
        r.type(step(AutoScript.Kind.TYPE, "chat", "box", "", "A"), 2000);
        r.type(step(AutoScript.Kind.TYPE, "chat", "box", "", "An"), 3000);
        r.tap(step(AutoScript.Kind.TAP, "chat", "row", "An", ""), 4000);
        r.type(step(AutoScript.Kind.TYPE, "chat", "message", "", "hi"), 5000);
        r.tap(step(AutoScript.Kind.TAP, "chat", "send", "", ""), 6000);
        r.type(step(AutoScript.Kind.TYPE, "chat", "message", "", ""), 7000);   // the app clears the box
        List<AutoScript.Step> steps = r.script.steps;
        assertEquals(AutoScript.Kind.LAUNCH, steps.get(0).kind);
        assertEquals(6, steps.size());
        assertEquals("An", steps.get(2).value);
        r.scroll(step(AutoScript.Kind.SCROLL_DOWN, "chat", "list", "", ""), 8000);
        r.scroll(step(AutoScript.Kind.SCROLL_DOWN, "chat", "list", "", ""), 9000);
        assertEquals(7, steps.size());
    }

    @Test
    public void aTypedNameBecomesAnInputEverywhereItNamesSomething() {
        AutoScript s = new AutoScript("1", "s");
        s.steps.add(step(AutoScript.Kind.TYPE, "chat", "box", "", "An"));
        s.steps.add(step(AutoScript.Kind.TAP, "chat", "row", "an", ""));
        s.steps.add(step(AutoScript.Kind.TAP, "chat", "other", "Andrew", ""));
        s.steps.add(step(AutoScript.Kind.TYPE, "chat", "message", "", "hello"));
        assertEquals(2, s.makeInput("An", "to"));
        assertEquals(1, s.makeInput("hello", "message"));
        assertEquals(0, s.makeInput("Andrew", "bad}name"));
        assertEquals(Arrays.asList("to", "message"), s.inputs());
        assertEquals("Andrew", s.steps.get(2).target.label);
        assertEquals("to Bo $1", AutoScript.fill("to {to}", values("to", "Bo $1")));
        assertEquals("{unknown}", AutoScript.fill("{unknown}", values()));
    }

    @Test
    public void aListInputRunsOncePerDifferentLine() {
        AutoScript s = new AutoScript("1", "s");
        s.steps.add(step(AutoScript.Kind.TYPE, "chat", "box", "", "{to}"));
        s.steps.add(step(AutoScript.Kind.TYPE, "chat", "message", "", "{message}"));
        s.each = "to";
        List<Map<String, String>> runs = s.runs(values("to", "An\n\n Binh \nAn", "message", "hi"));
        assertEquals(2, runs.size());
        assertEquals("Binh", runs.get(1).get("to"));
        assertEquals("hi", runs.get(1).get("message"));
        assertTrue(s.runs(values("to", "  ", "message", "hi")).isEmpty());
        s.each = "";
        assertEquals(1, s.runs(values("to", "An\nBinh", "message", "hi")).size());
    }

    @Test
    public void aNamedRowMustCarryThatName() {
        AutoScript.Target t = step(AutoScript.Kind.TAP, "chat", "row", "{to}", "").target;
        List<AutoMatcher.Seen> screen = new ArrayList<>(Arrays.asList(
                seen("row", "Andrew", false, 100), seen("row", "An", false, 200)));
        assertEquals(1, AutoMatcher.find(t, values("to", "An"), screen, false).index);
        assertEquals(-1, AutoMatcher.find(t, values("to", "Chi"), screen, false).index);
        screen.add(seen("row", "An", false, 300));
        AutoMatcher.Result two = AutoMatcher.find(t, values("to", "An"), screen, false);
        assertEquals(-1, two.index);
        assertTrue(two.unsure);
    }

    @Test
    public void equalElementsAreToldApartByPlaceOnlyForFixedNames() {
        AutoScript.Target t = step(AutoScript.Kind.TAP, "app", "ok", "OK", "").target;
        List<AutoMatcher.Seen> screen = Arrays.asList(seen("ok", "OK", false, 900), seen("ok", "OK", false, 120));
        assertEquals(1, AutoMatcher.find(t, values(), screen, false).index);
    }

    @Test
    public void typingGoesOnlyIntoFields() {
        AutoScript.Target t = step(AutoScript.Kind.TYPE, "app", "box", "old text", "x").target;
        List<AutoMatcher.Seen> screen = Arrays.asList(seen("box", "old text", false, 100),
                seen("box", "something else", true, 200));
        assertEquals(1, AutoMatcher.find(t, values(), screen, true).index);
    }

    @Test
    public void nothingIsTypedIntoADifferentField() {
        AutoScript.Target t = step(AutoScript.Kind.TYPE, "chat", "message", "", "hi").target;
        assertEquals(-1, AutoMatcher.find(t, values(), Arrays.asList(seen("search", "", true, 100)), true).index);
    }

    @Test
    public void theSearchBoxHoldingANameIsNotItsRow() {
        AutoScript.Target t = step(AutoScript.Kind.TAP, "chat", "", "{to}", "").target;
        List<AutoMatcher.Seen> screen = Arrays.asList(seen("search", "An", true, 50), seen("row", "An", false, 200));
        assertEquals(1, AutoMatcher.find(t, values("to", "An"), screen, false).index);
    }

    @Test
    public void goingHomeStartsTheNextAppAgain() {
        AutoRecorder r = new AutoRecorder(new AutoScript("1", "s"));
        r.tap(step(AutoScript.Kind.TAP, "notes", "a", "A", ""), 10000);
        r.wentHome();
        r.tap(step(AutoScript.Kind.TAP, "chat", "b", "B", ""), 11000);
        assertEquals(4, r.script.steps.size());
        assertEquals(AutoScript.Kind.LAUNCH, r.script.steps.get(2).kind);
    }

    @Test
    public void pressingASuggestionKeepsWhatWasTyped() {
        AutoRecorder r = new AutoRecorder(new AutoScript("1", "s"));
        r.type(step(AutoScript.Kind.TYPE, "chat", "to", "", "555"), 1000);
        r.type(step(AutoScript.Kind.TYPE, "chat", "to", "", "555,  "), 3000);
        r.tap(step(AutoScript.Kind.TAP, "chat", "", "Send to 555", ""), 3050);
        assertEquals("555", r.script.steps.get(1).value);
        r.type(step(AutoScript.Kind.TYPE, "chat", "message", "", "h"), 5000);
        r.type(step(AutoScript.Kind.TYPE, "chat", "message", "", "hi"), 5100);
        r.tap(step(AutoScript.Kind.TAP, "chat", "send", "", ""), 5150);
        assertEquals("hi", r.script.steps.get(3).value);
    }

    @Test
    public void aPressRewritingItsFieldIsNotTyping() {
        AutoRecorder r = new AutoRecorder(new AutoScript("1", "s"));
        r.type(step(AutoScript.Kind.TYPE, "chat", "to", "", "555"), 1000);
        r.tap(step(AutoScript.Kind.TAP, "chat", "", "Send to 555", ""), 3000);
        r.type(step(AutoScript.Kind.TYPE, "chat", "to", "", "555, "), 3050);
        r.type(step(AutoScript.Kind.TYPE, "chat", "to", "", " "), 3100);
        r.type(step(AutoScript.Kind.TYPE, "chat", "to", "", "555,  "), 3120);
        assertEquals(3, r.script.steps.size());
        r.type(step(AutoScript.Kind.TYPE, "chat", "message", "", "hi"), 5000);
        assertEquals(4, r.script.steps.size());
    }

    @Test
    public void anAppScrollingByItselfIsNotAStep() {
        AutoRecorder r = new AutoRecorder(new AutoScript("1", "s"));
        r.tap(step(AutoScript.Kind.TAP, "chat", "send", "", ""), 1000);
        r.scroll(step(AutoScript.Kind.SCROLL_UP, "chat", "list", "", ""), 1200);
        r.changedScreen(5000);
        r.scroll(step(AutoScript.Kind.SCROLL_UP, "chat", "list", "", ""), 5300);
        assertEquals(2, r.script.steps.size());
        r.scroll(step(AutoScript.Kind.SCROLL_DOWN, "chat", "list", "", ""), 9000);
        assertEquals(3, r.script.steps.size());
    }

    @Test
    public void thePassCoversItsAppsOnlyWhileTheFlowRuns() {
        AutoPass.open(Arrays.asList("chat"), 1000);
        assertTrue(AutoPass.covers("chat", 2000));
        assertTrue(!AutoPass.covers("bank", 2000));
        AutoPass.renew(60_000);
        assertTrue(AutoPass.covers("chat", 120_000));
        assertTrue(!AutoPass.covers("chat", 60_000 + AutoPass.LASTS_MS));
        AutoPass.renew(500_000);
        assertTrue(!AutoPass.covers("chat", 500_001));
        AutoPass.open(Arrays.asList("chat"), 600_000);
        assertEquals(1, AutoPass.close().size());
        assertTrue(!AutoPass.covers("chat", 600_001));
    }

    @Test
    public void twoOfTheSameNameStopTheFlowEvenIfOneLooksCloser() {
        AutoScript s = new AutoScript("1", "s");
        AutoScript.Step tap = step(AutoScript.Kind.TAP, "chat", "", "An", "");
        tap.target.desc = "An, online";
        s.steps.add(tap);
        s.makeInput("An", "to");
        assertEquals("", tap.target.desc);
        tap.target.desc = "An, online";
        AutoMatcher.Seen first = seen("", "An", false, 100);
        first.desc = "An, online";
        AutoMatcher.Result r = AutoMatcher.find(tap.target, values("to", "An"),
                Arrays.asList(first, seen("", "An", false, 300)), false);
        assertEquals(-1, r.index);
        assertTrue(r.unsure);
    }

    @Test
    public void aScriptSurvivesStorage() throws Exception {
        AutoScript s = new AutoScript("1", "send");
        s.each = "to";
        s.steps.add(step(AutoScript.Kind.TAP, "chat", "row", "{to}", ""));
        AutoScript back = AutoScript.fromJson(s.toJson());
        assertEquals("to", back.each);
        assertEquals("{to}", back.steps.get(0).target.label);
        assertEquals(100, back.steps.get(0).target.y);
    }

    @Test(expected = org.json.JSONException.class)
    public void aScriptWithAnUnknownStepIsNotLoadedShortened() throws Exception {
        AutoScript s = new AutoScript("1", "s");
        s.steps.add(step(AutoScript.Kind.TAP, "chat", "a", "b", ""));
        org.json.JSONObject o = s.toJson();
        o.getJSONArray("steps").getJSONObject(0).put("kind", "FUTURE");
        AutoScript.fromJson(o);
    }

    // ------------------------------------------------------------------ rows

    private static AutoScript twoInputs() {
        AutoScript s = new AutoScript("1", "s");
        s.steps.add(step(AutoScript.Kind.TYPE, "chat", "box", "", "{to}"));
        s.steps.add(step(AutoScript.Kind.TYPE, "chat", "message", "", "{message}"));
        s.each = "to,message";
        return s;
    }

    @Test
    public void aRowGivesEachInputItsOwnValue() {
        AutoScript s = twoInputs();
        List<Map<String, String>> runs = s.runs(values(AutoScript.ROWS,
                "An | hi An\n\nBinh | hello Binh\nAn | hi An\n"));
        assertEquals(2, runs.size());
        assertEquals("Binh", runs.get(1).get("to"));
        assertEquals("hello Binh", runs.get(1).get("message"));
        assertTrue(!runs.get(0).containsKey(AutoScript.ROWS));
    }

    @Test
    public void aBadRowIsReportedByLine() {
        AutoScript s = twoInputs();
        assertEquals(null, s.check(values(AutoScript.ROWS, "An | hi\nBinh | yo")));
        assertEquals("Line 2 needs 2 values: to | message", s.check(values(AutoScript.ROWS, "An | hi\nBinh")));
        assertEquals("Line 1 has an empty value", s.check(values(AutoScript.ROWS, "An |")));
    }

    @Test
    public void aNameOutsideTheRowsStaysTheSameForEveryRun() {
        AutoScript s = twoInputs();
        s.steps.add(step(AutoScript.Kind.TYPE, "chat", "sign", "", "{sign}"));
        s.each = "to";
        List<Map<String, String>> runs = s.runs(values("to", "An\nBinh", "message", "hi", "sign", "T"));
        assertEquals(2, runs.size());
        assertEquals("T", runs.get(1).get("sign"));
    }

    // ------------------------------------------------------------------ blocks

    private static AutoScript.Step kind(AutoScript.Kind k, String value) {
        AutoScript.Step s = new AutoScript.Step(k, "chat");
        s.value = value;
        return s;
    }

    @Test
    public void blocksNestAndKnowTheirEnds() {
        AutoScript s = new AutoScript("1", "s");
        s.steps.add(kind(AutoScript.Kind.IF_SEEN, "Ok"));          // 0
        s.steps.add(kind(AutoScript.Kind.REPEAT, "3"));            // 1
        s.steps.add(kind(AutoScript.Kind.WAIT, "10"));             // 2
        s.steps.add(kind(AutoScript.Kind.END, ""));                // 3
        s.steps.add(kind(AutoScript.Kind.ELSE, ""));               // 4
        s.steps.add(kind(AutoScript.Kind.WAIT, "20"));             // 5
        s.steps.add(kind(AutoScript.Kind.END, ""));                // 6
        AutoScript.Blocks b = AutoScript.blocks(s.steps);
        assertTrue(b != null);
        assertEquals(6, b.end[0]);
        assertEquals(4, b.elseAt[0]);
        assertEquals(6, b.end[4]);
        assertEquals(3, b.end[1]);
        assertEquals(1, b.opener[3]);
        assertEquals(2, b.depth[2]);
        assertEquals(1, b.depth[5]);
        assertEquals(0, b.depth[6]);
    }

    @Test
    public void brokenBlocksAreRefused() {
        AutoScript open = new AutoScript("1", "s");
        open.steps.add(kind(AutoScript.Kind.REPEAT, "2"));
        assertTrue(!open.balanced());
        AutoScript extra = new AutoScript("1", "s");
        extra.steps.add(kind(AutoScript.Kind.END, ""));
        assertTrue(!extra.balanced());
        AutoScript elseInLoop = new AutoScript("1", "s");
        elseInLoop.steps.add(kind(AutoScript.Kind.REPEAT, "2"));
        elseInLoop.steps.add(kind(AutoScript.Kind.ELSE, ""));
        elseInLoop.steps.add(kind(AutoScript.Kind.END, ""));
        assertTrue(!elseInLoop.balanced());
        AutoScript twoElses = new AutoScript("1", "s");
        twoElses.steps.add(kind(AutoScript.Kind.IF_MISSING, "x"));
        twoElses.steps.add(kind(AutoScript.Kind.ELSE, ""));
        twoElses.steps.add(kind(AutoScript.Kind.ELSE, ""));
        twoElses.steps.add(kind(AutoScript.Kind.END, ""));
        assertTrue(!twoElses.balanced());
    }

    @Test
    public void removingABlockKeepsWhatWasInside() {
        AutoScript s = new AutoScript("1", "s");
        s.steps.add(kind(AutoScript.Kind.IF_SEEN, "Ok"));
        s.steps.add(kind(AutoScript.Kind.WAIT, "10"));
        s.steps.add(kind(AutoScript.Kind.ELSE, ""));
        s.steps.add(kind(AutoScript.Kind.WAIT, "20"));
        s.steps.add(kind(AutoScript.Kind.END, ""));
        s.removeBlock(2);
        assertEquals(2, s.steps.size());
        assertEquals("10", s.steps.get(0).value);
        assertEquals("20", s.steps.get(1).value);
        assertTrue(s.balanced());
    }

    @Test(expected = org.json.JSONException.class)
    public void aFlowWithBrokenBlocksIsNotLoaded() throws Exception {
        AutoScript s = new AutoScript("1", "s");
        s.steps.add(kind(AutoScript.Kind.WHILE_SEEN, "x"));
        AutoScript.fromJson(s.toJson());
    }

    @Test
    public void blocksSurviveStorage() throws Exception {
        AutoScript s = new AutoScript("1", "s");
        s.steps.add(kind(AutoScript.Kind.REPEAT, "{n}"));
        s.steps.add(kind(AutoScript.Kind.END, ""));
        AutoScript back = AutoScript.fromJson(s.toJson());
        assertEquals(AutoScript.Kind.REPEAT, back.steps.get(0).kind);
        assertEquals(Arrays.asList("n"), back.inputs());
    }

    // ------------------------------------------------------------------ scripts

    @Test
    public void aScriptAsksForTheVarsItUses() {
        AutoScript s = new AutoScript("1", "s");
        s.steps.add(kind(AutoScript.Kind.SCRIPT, "type(vars.to); tap(vars[\"the thing\"]); var x = {a};"));
        assertEquals(Arrays.asList("to", "the thing"), s.inputs());
    }

    @Test
    public void theGuardRefusesWhatReachesOutside() {
        assertEquals(null, AutoJs.guard("open(\"A\"); tap(vars.x);"));
        assertTrue(AutoJs.guard("import * as os from 'os'").contains("import"));
        assertTrue(AutoJs.guard("eval('1')").contains("eval"));
        assertTrue(AutoJs.guard("std.open('/x')").contains("std"));
        assertTrue(AutoJs.guard("  ").contains("empty"));
        assertTrue(AutoJs.guard(new String(new char[AutoJs.MAX_SOURCE + 1]).replace('\0', 'a')).contains("longer"));
    }

    @Test
    public void appsAScriptOpensAreFoundBeforeItRuns() {
        assertEquals(Arrays.asList("Zalo", "com.x.y"),
                AutoJs.openedApps("open('Zalo'); open( \"com.x.y\" ); open('Zalo'); open(name)"));
    }

    @Test
    public void aScriptTargetMatchesTextOrDescriptionButNeverTwo() {
        AutoScript.Target t = new AutoScript.Target();
        t.any = "Send";
        AutoMatcher.Seen byText = seen("", "Send", false, 100);
        AutoMatcher.Seen byDesc = seen("", "", false, 200);
        byDesc.desc = "Send";
        assertEquals(1, AutoMatcher.find(t, values(), Arrays.asList(seen("", "Other", false, 50), byDesc), false).index);
        assertEquals(0, AutoMatcher.find(t, values(), Arrays.asList(byText, seen("", "Other", false, 50)), false).index);
        AutoMatcher.Result two = AutoMatcher.find(t, values(), Arrays.asList(byText, byDesc), false);
        assertEquals(-1, two.index);
        assertTrue(two.unsure);
        AutoMatcher.Seen field = seen("", "Send", true, 300);
        assertEquals(-1, AutoMatcher.find(t, values(), Arrays.asList(field), false).index);
    }

    // ------------------------------------------------------------------ the JavaScript bridge

    private static boolean hasNode() {
        try {
            Process p = new ProcessBuilder("node", "--version").redirectErrorStream(true).start();
            p.getInputStream().readAllBytes();
            return p.waitFor() == 0;
        } catch (Exception e) {
            return false;
        }
    }

    /** The bridge under node, with a stand-in for QuickJS's std module. */
    private static List<String> underNode(java.io.File dir, String source) throws Exception {
        String bridge = new String(java.nio.file.Files.readAllBytes(
                java.nio.file.Paths.get("src/main/assets/automation/bridge.js")), "UTF-8")
                .replace("import * as std from \"std\";", "");
        String shim = "const fs = require('fs');\n"
                + "let buf = '';\n"
                + "function getline() {\n"
                + "  for (;;) {\n"
                + "    const i = buf.indexOf('\\n');\n"
                + "    if (i >= 0) { const l = buf.slice(0, i); buf = buf.slice(i + 1); return l; }\n"
                + "    const b = Buffer.alloc(4096); let n;\n"
                + "    try { n = fs.readSync(0, b, 0, 4096, null); } catch (e) { if (e.code === 'EAGAIN') continue; if (e.code === 'EOF') n = 0; else throw e; }\n"
                + "    if (n === 0) return null;\n"
                + "    buf += b.toString('utf8', 0, n);\n"
                + "  }\n"
                + "}\n"
                + "const std = { in: { getline }, out: { puts: (s) => fs.writeSync(1, s), flush: () => {} },\n"
                + "  loadFile: (p) => fs.readFileSync(p, 'utf8') };\n"
                + "const scriptArgs = ['bridge', process.argv[2]];\n";
        java.nio.file.Files.write(new java.io.File(dir, "harness.js").toPath(), (shim + bridge).getBytes("UTF-8"));
        java.nio.file.Files.write(new java.io.File(dir, "script.js").toPath(), source.getBytes("UTF-8"));
        return Arrays.asList("node", new java.io.File(dir, "harness.js").getPath(), new java.io.File(dir, "script.js").getPath());
    }

    private static AutoJs.Result runUnderNode(String source, AutoJs.Api api, long limit) throws Exception {
        org.junit.Assume.assumeTrue(hasNode());
        java.io.File dir = java.nio.file.Files.createTempDirectory("autojs").toFile();
        org.json.JSONObject init = new org.json.JSONObject()
                .put("vars", new org.json.JSONObject().put("to", "An"))
                .put("saved", new org.json.JSONObject().put("team", "x"))
                .put("run", 1).put("count", 2);
        return AutoJs.execute(underNode(dir, source), dir, init, api, new AutoJs.Run(), limit);
    }

    @Test
    public void aScriptTalksToTheHost() throws Exception {
        List<String> calls = new ArrayList<>();
        AutoJs.Result r = runUnderNode(
                "open('Demo'); const ok = tap('Go'); log('tapped', ok, vars.to, saved.team, run, count);\n"
                        + "if (!seen('Nope')) log('not seen'); const words = read(); log(words.length, words[1]);\n"
                        + "typeInto('Name', vars.to); return;",
                (cmd, a) -> {
                    calls.add(cmd + ":" + a);
                    switch (cmd) {
                        case "seen": return false;
                        case "read": return new org.json.JSONArray(Arrays.asList("a", "b"));
                        default: return true;
                    }
                }, 20_000);
        assertTrue(r.message, r.ok);
        assertEquals(Arrays.asList("tapped true An x 1 2", "not seen", "2 b"), r.log);
        assertEquals(5, calls.size());
        assertEquals("open:{\"app\":\"Demo\"}", calls.get(0));
    }

    @Test
    public void aFailedCommandCanBeCaughtOrEndsTheScript() throws Exception {
        AutoJs.Api failing = (cmd, a) -> {
            throw new AutoJs.Failure("nothing called " + a.optString("t"));
        };
        AutoJs.Result caught = runUnderNode(
                "try { tap('x'); } catch (e) { log('caught ' + e.message); }", failing, 20_000);
        assertTrue(caught.message, caught.ok);
        assertEquals(Arrays.asList("caught nothing called x"), caught.log);
        AutoJs.Result ended = runUnderNode("tap('y');", failing, 20_000);
        assertTrue(!ended.ok);
        assertEquals("Script: nothing called y", ended.message);
    }

    @Test
    public void stopEndsTheWholeFlowWithItsReason() throws Exception {
        AutoJs.Result r = runUnderNode("log('a'); stop('no more people'); log('b');", (c, a) -> true, 20_000);
        assertTrue(!r.ok);
        assertEquals("Script: no more people", r.message);
        assertEquals(Arrays.asList("a"), r.log);
    }

    @Test
    public void aScriptThatDoesNotParseSaysSo() throws Exception {
        AutoJs.Result r = runUnderNode("if (", (c, a) -> true, 20_000);
        assertTrue(!r.ok);
        assertTrue(r.message, r.message.startsWith("Script: syntax:"));
    }

    @Test
    public void aScriptThatNeverEndsIsCutOff() throws Exception {
        AutoJs.Result r = runUnderNode("while (true) {}", (c, a) -> true, 800);
        assertTrue(!r.ok);
        assertTrue(r.message, r.message.startsWith("Script ran longer"));
    }

    @Test
    public void aScriptCannotReachTheHostOutsideItsFunctions() throws Exception {
        AutoJs.Result r = runUnderNode("log(typeof std, typeof scriptArgs === 'undefined' ? 'x' : 'y', typeof init, typeof send);",
                (c, a) -> true, 20_000);
        assertTrue(r.message, r.ok);
    }

    // ------------------------------------------------------------------ commands

    @Test
    public void aCommandIsOneLowerCaseWord() {
        assertEquals("gpt", AutoCommands.asName(" GPT "));
        assertEquals(null, AutoCommands.asName("two words"));
        assertEquals(null, AutoCommands.asName("1abc"));
        assertEquals(null, AutoCommands.asName(""));
        assertEquals("a-b_c", AutoCommands.asName("a-b_c"));
    }

    private static AutoScript oneInput() {
        AutoScript s = new AutoScript("1", "gpt");
        s.steps.add(step(AutoScript.Kind.TYPE, "chat", "box", "", "{message}"));
        return s;
    }

    @Test
    public void everythingAfterTheCommandFillsASingleInput() {
        AutoCommands.Args a = AutoCommands.args(oneInput(), "reply with | works", values());
        assertEquals(null, a.error);
        assertEquals("reply with | works", a.values.get("message"));
        assertTrue(AutoCommands.args(oneInput(), "  ", values()).values.isEmpty());
    }

    @Test
    public void severalValuesAreDividedByBars() {
        AutoScript s = twoInputs();
        s.each = "";
        AutoCommands.Args a = AutoCommands.args(s, "An | hi An", values());
        assertEquals("An", a.values.get("to"));
        assertEquals("hi An", a.values.get("message"));
        assertEquals("An", AutoCommands.args(s, "An", values()).values.get("to"));
        assertTrue(!AutoCommands.args(s, "An", values()).values.containsKey("message"));
        assertEquals("This flow takes 2 values: to | message", AutoCommands.args(s, "a | b | c", values()).error);
    }

    @Test
    public void aListInputTakesNamesDividedByCommas() {
        AutoScript s = twoInputs();
        s.each = "to";
        AutoCommands.Args a = AutoCommands.args(s, "An, Binh ,, Chi | hello", values());
        assertEquals("An\nBinh\nChi", a.values.get("to"));
        assertEquals("hello", a.values.get("message"));
    }

    @Test
    public void rowsAreDividedBySemicolons() {
        AutoCommands.Args a = AutoCommands.args(twoInputs(), "An|hi; Binh | yo ;", values());
        assertEquals("An | hi\nBinh | yo", a.values.get(AutoScript.ROWS));
    }

    @Test
    public void aSavedVariableStandsInForItsName() {
        AutoScript s = twoInputs();
        s.each = "to";
        Map<String, String> saved = values("team", "Alice\nBob", "greeting", "hello all", "rows", "A | x\nB | y");
        AutoCommands.Args a = AutoCommands.args(s, "@Team | @greeting", saved);
        assertEquals("Alice\nBob", a.values.get("to"));
        assertEquals("hello all", a.values.get("message"));
        AutoCommands.Args table = AutoCommands.args(twoInputs(), "@rows; C | z", saved);
        assertEquals("A | x\nB | y\nC | z", table.values.get(AutoScript.ROWS));
        assertEquals("@nobody", AutoCommands.args(oneInput(), "@nobody", saved).values.get("message"));
    }

    @Test
    public void aFlowWithoutInputsTakesNoValues() {
        AutoScript s = new AutoScript("1", "s");
        s.steps.add(step(AutoScript.Kind.TAP, "chat", "ok", "OK", ""));
        assertEquals("This flow takes no values", AutoCommands.args(s, "x", values()).error);
    }

    @Test
    public void aCommandSurvivesStorage() throws Exception {
        AutoScript s = new AutoScript("1", "s");
        s.command = "gpt";
        assertEquals("gpt", AutoScript.fromJson(s.toJson()).command);
        org.json.JSONObject old = s.toJson();
        old.remove("command");
        assertEquals("", AutoScript.fromJson(old).command);
    }
}
