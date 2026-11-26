package com.plainphone.app;

import android.app.Activity;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Shared board surface: the Home chess panel and the Workspace chess panel use the same
 *  rules and gestures — this view owns the whole game (position, history, legality, SAN,
 *  the bundled Stockfish integration) and is otherwise a plain custom {@link View}. */
final class ChessBoardView extends View {
    private final Activity host;
    private final Runnable onChanged;
    // Fired instead of onChanged for a pure engine-analysis progress update (Stockfish's
    // iterative deepening streams several of these a second while a search runs) — those
    // never touch the position/move tree, but onChanged's own host callbacks all rebuild the
    // ENTIRE moves grid unconditionally on every fire. For a long game that rebuild is
    // genuinely expensive (100+ plies measured at 150-200ms each); routing analysis ticks
    // through onChanged too meant every one of them re-paid that cost just to update a
    // couple of eval lines, which is what made the whole UI thread — and so all scrolling —
    // stay busy for a second or more right after a big game finished loading and its first
    // real analysis started streaming in.
    private final Runnable onAnalysisChanged;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    // Kept separate from board/highlight paint: legal-move hints can never tint a piece bitmap.
    private final Paint piecePaint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
    private final Paint textPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint coordPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private char[][] position = startingPosition();
    private final Map<String, Bitmap> images = new HashMap<>();
    // Every played move is a node in a tree, not an entry truncated away on going back and
    // playing something else — root is the start position, `current` is whatever position
    // is on screen right now. The "highlighted" line the moves grid shows bold is simply the
    // path from root to `current`; any sibling branch off that path (recorded by going back
    // and playing a different move there) renders dimmed below it, exactly reversible by
    // navigating into it — no separate "promote" step, no truncation, ever. Built in the
    // constructor, not here: it needs whiteTurn/castleRights already at their real starting
    // values, not the defaults a field initializer would see this early.
    // Not final: loading a game from a PGN file replaces the whole tree (see
    // resetToStartPosition) rather than keeping whatever game was already on screen.
    private MoveNode root;
    private MoveNode current;
    private boolean whiteTurn = true;
    // WK, WQ, BK, BQ castling rights; they are saved with every history state.
    private int castleRights = 1 | 2 | 4 | 8;
    private int dragRow = -1, dragCol = -1;
    private float downX, downY;
    private float dragX, dragY;
    private boolean draggingPiece;
    private int selectedRow = -1, selectedCol = -1;
    private final android.view.GestureDetector doubleTap;
    private String boardTheme = "default";
    private String pieceTheme = "fritz";
    private int light = 0xFF393A3C, dark = 0xFF1D1E20;
    private Bitmap boardLightTile, boardDarkTile;
    private String gameOverText; // null while the game (at the displayed position) is ongoing
    // The imported/pasted game's own recorded PGN result ("1-0"/"0-1"/"1/2-1/2"), set via
    // setKnownResult once a library entry or a freshly-parsed PGN carries one — most real
    // games end by resignation/draw agreement/time, not an actual mate or stalemate on the
    // board, so pgnResult() can't derive those from gameOverText the way it does for a game
    // played out live here. "*" (PGN's own "still open" token) means none is known.
    private String knownResult = "*";
    // Latest background-analysis result as display lines ("+0.34 d14  Nf3 Nc6 Bb5 Bb4 O-O"),
    // one per MultiPV candidate — kept as separate strings rather than one joined blob so the
    // UI can ellipsize each line on its own instead of letting a long one wrap to a second
    // line — and a generation counter so a slow analysis for a position the user has since
    // moved past can recognize itself as stale and get thrown away instead of overwriting a
    // newer one.
    private List<String> engineSummary = new ArrayList<>();
    private int analysisGeneration;
    // True only inside loadSanMoves's replay loop — suppresses commitMove/restoreNode's own
    // per-move onChanged/requestAnalysis so replaying a whole game doesn't queue one engine
    // analysis request per ply (see the comments at each call site).
    private boolean bulkLoading;

    // --- puzzle-solving mode ---------------------------------------------
    // While active, a tap only commits if it matches the next expected move in
    // puzzleSolution — anything else is rejected rather than played. Cleared by any other
    // way of changing the board (a fresh game load, reset) so a stray puzzle state never
    // outlives the position it belonged to.
    private boolean puzzleMode;
    private List<String> puzzleSolution;
    private boolean puzzleSolved;
    private Runnable onPuzzleWrongMove;
    private Runnable onPuzzleSolved;
    // Bumped by anything that replaces or jumps the displayed position (a fresh game/puzzle
    // load, or navigating elsewhere) — lets a delayed callback scheduled against the old
    // position (the puzzle auto-reply below, or askStockfish's background answer) recognize
    // itself as stale and drop out instead of committing a move against a position it was
    // never computed for.
    private int boardGeneration;

    // Display-only: the underlying `position`/MoveNode board coordinates never change with
    // this — every screen-space computation (drawing, touch hit-testing) runs the board
    // index through flip() on the way out and back in, so legality/SAN/history logic never
    // needs to know which way the board is currently drawn.
    private boolean flipped;

    // --- arrow/circle annotations (lichess/chess.com-style board markup) ------------------
    // One color only — lichess's own default "green" — same idea as chessground's own
    // arrowMargin/lineWidth ratios (see drawArrow/drawOneAnnotation). Drawing the exact same
    // arrow (or circle) again removes it; no color picker.
    private static final int ANNOTATION_COLOR = 0xFF1B4F91;
    private static final long LONG_PRESS_MS = 450;
    private final android.os.Handler gestureHandler = new android.os.Handler();
    private final Runnable armAnnotate = this::onLongPressArm;
    // True once the long-press timer has fired for the current touch sequence — from then
    // until ACTION_UP, this touch draws an arrow/circle instead of selecting or moving a
    // piece, however the down event's own grabbedPiece check may have already started that.
    private boolean annotating;
    private boolean gestureDead; // set by a cancelled/multi-touch gesture; cleared on the next ACTION_DOWN
    private int annotateRow = -1, annotateCol = -1;
    private float annotateX, annotateY; // live drag point while annotating

    ChessBoardView(Activity host, Runnable onChanged, Runnable onAnalysisChanged) {
        super(host);
        this.host = host;
        this.onChanged = onChanged;
        this.onAnalysisChanged = onAnalysisChanged;
        setFocusable(true);
        textPaint.setTypeface(android.graphics.Typeface.create(android.graphics.Typeface.SERIF, android.graphics.Typeface.NORMAL));
        coordPaint.setTypeface(Fonts.current(host));
        setBoardTheme(boardTheme);
        root = new MoveNode(null, position, whiteTurn, castleRights, null);
        current = root;
        doubleTap = new android.view.GestureDetector(host, new android.view.GestureDetector.SimpleOnGestureListener() {
            @Override public boolean onDoubleTap(android.view.MotionEvent e) {
                return handleDoubleTap(e);
            }
        });
        requestAnalysis();
    }

    private static char[][] startingPosition() {
        return new char[][]{
                {'r','n','b','q','k','b','n','r'},
                {'p','p','p','p','p','p','p','p'},
                {0,0,0,0,0,0,0,0},{0,0,0,0,0,0,0,0},
                {0,0,0,0,0,0,0,0},{0,0,0,0,0,0,0,0},
                {'P','P','P','P','P','P','P','P'},
                {'R','N','B','Q','K','B','N','R'} };
    }

    /** Discards the game on screen entirely and starts fresh from the standard opening
     *  position — the first step of loading a different game from an imported PGN file
     *  (see {@link #loadSanMovesAsync}), as opposed to {@link #first}/{@link #jumpToNode} which
     *  navigate within the existing tree. */
    void resetToStartPosition() {
        boardGeneration++;
        synchronized (positionLock) {   // see restoreNode
            position = startingPosition();
            whiteTurn = true;
            castleRights = 1 | 2 | 4 | 8;
            root = new MoveNode(null, position, whiteTurn, castleRights, null);
            current = root;
        }
        selectedRow = selectedCol = -1;
        draggingPiece = false;
        dragRow = dragCol = -1;
        puzzleMode = false;
        knownResult = "*";
        updateGameOverStatus();
        // Suppressed during loadSanMoves's replay (see bulkLoading) — this is the position's
        // very first reset, instantly superseded by the loop and the final restoreNode that
        // follow, so firing a real analysis request for it is pure waste, same reasoning as
        // commitMove/restoreNode's own guards.
        if (!bulkLoading) {
            onChanged.run();
            requestAnalysis();
            invalidate();
        }
    }

    /** Loads a puzzle position from a FEN (piece placement + side to move + castling rights —
     *  the same three fields {@link #toFen} writes, everything else in a FEN string is
     *  ignored) and arms puzzle-solving mode: a tap only commits if it matches
     *  {@code solutionUci[current.ply()]}; a correct move auto-plays the solution's next
     *  (opponent) move after a short pause, and the puzzle is solved once every move in
     *  {@code solutionUci} has been played. */
    void loadPuzzle(String fen, List<String> solutionUci, Runnable onWrongMove, Runnable onSolved) {
        boardGeneration++;
        String[] fields = fen.split(" ");
        char[][] board = new char[8][8];
        String[] rows = fields[0].split("/");
        for (int r = 0; r < Math.min(8, rows.length); r++) {
            int c = 0;
            for (char ch : rows[r].toCharArray()) {
                if (c >= 8) break;
                if (Character.isDigit(ch)) c += ch - '0';
                else board[r][c++] = ch;
            }
        }
        boolean white = fields.length < 2 || !fields[1].equals("b");
        int rights = 0;
        String castling = fields.length > 2 ? fields[2] : "";
        if (castling.indexOf('K') >= 0) rights |= 1;
        if (castling.indexOf('Q') >= 0) rights |= 2;
        if (castling.indexOf('k') >= 0) rights |= 4;
        if (castling.indexOf('q') >= 0) rights |= 8;

        synchronized (positionLock) {   // see restoreNode
            position = board;
            whiteTurn = white;
            castleRights = rights;
            root = new MoveNode(null, position, whiteTurn, castleRights, null);
            current = root;
        }
        selectedRow = selectedCol = -1;
        draggingPiece = false;
        dragRow = dragCol = -1;

        puzzleMode = true;
        puzzleSolution = new ArrayList<>(solutionUci);
        puzzleSolved = false;
        knownResult = "*"; // a puzzle position has no PGN game result to show
        onPuzzleWrongMove = onWrongMove;
        onPuzzleSolved = onSolved;

        updateGameOverStatus();
        onChanged.run();
        requestAnalysis();
        invalidate();
    }

    /** Null outside puzzle mode; otherwise what the status line should show instead of the
     *  normal "White/Black to move". */
    String puzzleStatusText() {
        if (!puzzleMode) return null;
        if (puzzleSolved) return "Puzzle solved!";
        return (whiteTurn ? "White" : "Black") + " to find the best move";
    }

    /** The expected move is read off {@code current}'s own ply (0 at the puzzle's start
     *  position, same as {@link MoveNode#ply()}) rather than a separately-tracked step
     *  counter — a counter can only ever advance, so it silently went stale the moment move
     *  navigation (the transport row, a moves-grid jump) moved {@code current} back to an
     *  earlier position without it: replaying the exact right move from there was checked
     *  against a too-far-advanced solution index and rejected as wrong. Ply is intrinsic to
     *  the node, so there's nothing left to fall out of sync. */
    private boolean matchesPuzzleMove(int fromRow, int fromCol, int toRow, int toCol) {
        if (puzzleSolution == null || current.ply() >= puzzleSolution.size()) return false;
        String expected = puzzleSolution.get(current.ply());
        String actual = uciMove(fromRow, fromCol, toRow, toCol);
        String a = actual.length() > 4 ? actual.substring(0, 4) : actual;
        String e = expected.length() > 4 ? expected.substring(0, 4) : expected;
        return a.equals(e);
    }

    /** Called right after the player's own correct move has been committed (so {@code current}
     *  already sits one ply past where {@link #matchesPuzzleMove} checked it): if the puzzle
     *  isn't done, auto-plays the solution's next (opponent) move after a short pause so it
     *  reads as a reply rather than an instant swap. */
    private void advancePuzzleAfterPlayerMove() {
        if (current.ply() >= puzzleSolution.size()) {
            puzzleSolved = true;
            onChanged.run();
            if (onPuzzleSolved != null) onPuzzleSolved.run();
            return;
        }
        String replyUci = puzzleSolution.get(current.ply());
        int gen = boardGeneration;
        postDelayed(() -> {
            if (gen != boardGeneration) return; // a new puzzle/game/jump landed before this fired
            int[] mv = uciToSquares(replyUci);
            if (mv != null && in(mv[0], mv[1]) && in(mv[2], mv[3])) commitMove(mv[0], mv[1], mv[2], mv[3]);
            invalidate();
            if (current.ply() >= puzzleSolution.size()) {
                puzzleSolved = true;
                onChanged.run();
                if (onPuzzleSolved != null) onPuzzleSolved.run();
            }
        }, 450);
    }

    private int[] uciToSquares(String uci) {
        if (uci.length() < 4) return null;
        int fromCol = uci.charAt(0) - 'a', fromRow = 8 - (uci.charAt(1) - '0');
        int toCol = uci.charAt(2) - 'a', toRow = 8 - (uci.charAt(3) - '0');
        return new int[]{fromRow, fromCol, toRow, toCol};
    }

    // Serializes loadSanMovesAsync's background replays (a second one starting before the
    // first finishes would otherwise mutate `position`/`root` from two threads at once) and
    // lets a newer request recognize an older, still-running or still-queued one as stale.
    private final Object loadLock = new Object();
    private volatile int loadRequestGeneration;

    /** Loads a game parsed from PGN, off the UI thread: resets to the start position, then
     *  replays each SAN move by matching it against the legal moves from the position it
     *  lands on — reusing the exact same {@link #sanFor} that generates SAN for real moves,
     *  so a PGN's own notation (disambiguation included) lines up without a separate
     *  move-text engine. Stops at the first move that doesn't match a legal move (a corrupt
     *  or unsupported file) rather than leaving the board in a half-applied, potentially
     *  illegal state. For a long game, the replay itself (real chess move generation per
     *  ply, not just I/O) is enough synchronous CPU work that running it inline on the
     *  caller's thread — the UI thread, for every real caller of this — measurably froze
     *  touch input for a second or more.
     *  {@code knownResult} (see {@link #setKnownResult}) is applied as part of the same
     *  batch, not a separate call after this returns, since this returns before the board
     *  is actually updated. {@code onDone}, if given, runs on the UI thread right after the
     *  board does. A newer call before an older one finishes wins — the older one recognizes
     *  itself as superseded (via {@link #loadRequestGeneration}) and quietly does nothing,
     *  rather than the two racing to mutate the same position/tree. */
    void loadSanMovesAsync(List<String> sans, List<String> comments, String knownResult, Runnable onDone) {
        int myGen = ++loadRequestGeneration;
        new Thread(() -> {
            synchronized (loadLock) {
                if (myGen != loadRequestGeneration) return;
                bulkLoading = true;
                resetToStartPosition();
                for (int i = 0; i < sans.size(); i++) {
                    if (myGen != loadRequestGeneration) break; // superseded mid-replay
                    String san = normalizeSan(sans.get(i));
                    int[] move = findMoveBySan(san);
                    if (move == null) break;
                    commitMove(move[0], move[1], move[2], move[3]);
                    if (comments != null && i < comments.size()) {
                        String c = comments.get(i);
                        if (c != null && !c.isEmpty()) current.comment = c;
                    }
                }
                bulkLoading = false;
                if (myGen != loadRequestGeneration) return;
                setKnownResult(knownResult);
            }
            host.runOnUiThread(() -> {
                if (myGen != loadRequestGeneration) return;
                restoreNode(root);
                if (onDone != null) onDone.run();
            });
        }).start();
    }

    /** Sets (or clears, with {@code null}/empty) {@code node}'s comment and lets the host
     *  redraw whatever shows it (the moves grid's long-press menu label, a comment line
     *  under the board). */
    void setComment(MoveNode node, String comment) {
        node.comment = (comment == null || comment.isEmpty()) ? null : comment;
        onChanged.run();
    }

    /** {@link #mainlineSans()}'s comments, same order/index — "" where a mainline move has
     *  none, so callers can zip the two lists together 1:1. */
    List<String> mainlineComments() {
        List<String> out = new ArrayList<>();
        MoveNode n = root;
        while (!n.children.isEmpty()) { n = n.children.get(0); out.add(n.comment == null ? "" : n.comment); }
        return out;
    }

    /** PGN sometimes writes castling with digits ("0-0") instead of letters ("O-O"), and
     *  always carries check/mate/annotation glyphs ("+", "#", "!", "?") our own SAN
     *  generator never adds — stripped here so a PGN token can be compared directly
     *  against what {@link #sanFor} produces. */
    private String normalizeSan(String san) {
        String s = san.replace("0-0-0", "O-O-O").replace("0-0", "O-O");
        int end = s.length();
        while (end > 0 && "+#!?".indexOf(s.charAt(end - 1)) >= 0) end--;
        return s.substring(0, end);
    }

    private int[] findMoveBySan(String san) {
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            char moving = position[r][c];
            if (moving == 0 || Character.isUpperCase(moving) != whiteTurn) continue;
            for (int[] mv : legalMoves(r, c)) {
                char captured = position[mv[0]][mv[1]];
                boolean castle = Character.toUpperCase(moving) == 'K' && Math.abs(mv[1] - c) == 2;
                boolean promotes = Character.toUpperCase(moving) == 'P' && (mv[0] == 0 || mv[0] == 7);
                String candidate = castle ? (mv[1] > c ? "O-O" : "O-O-O")
                        : sanFor(moving, r, c, mv[0], mv[1], captured != 0, promotes);
                if (candidate.equals(san)) return new int[]{r, c, mv[0], mv[1]};
            }
        }
        return null;
    }

    List<String> engineSummary() { return engineSummary; }

    /** PGN player names are conventionally "Last, First" — the full form, doubled up for
     *  both sides in one "White vs Black" line, routinely wraps to two lines in the tight
     *  header space on both the Board tab and the Puzzles screen. Trims to just the last
     *  name when a comma's present; left alone otherwise (already short, or not written in
     *  that convention — e.g. "Deep Blue"). */
    static String shortName(String raw) {
        int comma = raw.indexOf(',');
        return comma < 0 ? raw : raw.substring(0, comma).trim();
    }

    static String pretty(String raw) {
        if (raw.equals("fritz")) return "Fritz";
        if (raw.equals("8bit")) return "8-Bit";
        String[] words = raw.replace('-', ' ').replace('_', ' ').split(" ");
        StringBuilder out = new StringBuilder();
        for (String word : words) {
            if (out.length() > 0) out.append(' ');
            out.append(word.length() == 0 ? word : Character.toUpperCase(word.charAt(0)) + word.substring(1));
        }
        return out.toString();
    }

    /** {@code slug} is the board asset's file slug (e.g. "walnut" for board-walnut.png),
     *  or "default" for the plain slate study look with no bundled texture. */
    void setBoardTheme(String slug) {
        boardTheme = slug;
        boardLightTile = null;
        boardDarkTile = null;
        if (!slug.equals("default")) {
            try (InputStream in = host.getAssets().open("chess_theme/board/board-" + slug + ".png")) {
                Bitmap full = BitmapFactory.decodeStream(in);
                // Bundled board art is a 2x2 repeating tile: light square top-left, dark top-right.
                if (full != null) {
                    int w = full.getWidth() / 2, h = full.getHeight() / 2;
                    boardLightTile = Bitmap.createBitmap(full, 0, 0, w, h);
                    boardDarkTile = Bitmap.createBitmap(full, w, 0, w, h);
                }
            } catch (Exception ignored) { }
        }
        if (boardLightTile != null) {
            invalidate();
            return;
        }
        if (slug.equals("default")) {
            light = Skin.pick(0xFF3A3B3D, 0xFFE7ECF5);
            dark = Skin.pick(0xFF1B1C1E, 0xFF8FA3C7);
        }
        else {
            float hue = (Math.abs(slug.hashCode()) % 360);
            light = Color.HSVToColor(new float[]{hue, .18f, .72f});
            dark = Color.HSVToColor(new float[]{hue, .42f, .34f});
        }
        invalidate();
    }

    /** The current theme's light/dark square art — null when the theme has no bundled
     *  texture (the "default" slate look), in which case {@link #boardLightColor}/
     *  {@link #boardDarkColor} are the flat fill to use instead. Exposed so the resize
     *  dialog's preview board can render the same theme the real board is showing,
     *  rather than a hardcoded placeholder pattern. */
    Bitmap boardLightTile() { return boardLightTile; }
    Bitmap boardDarkTile() { return boardDarkTile; }
    int boardLightColor() { return light; }
    int boardDarkColor() { return dark; }

    void setPieceTheme(String theme) { pieceTheme = theme; images.clear(); invalidate(); }

    boolean isFlipped() { return flipped; }
    void setFlipped(boolean f) { flipped = f; invalidate(); }
    void toggleFlip() { flipped = !flipped; invalidate(); }

    /** Board index (0-7) to/from the screen slot it's drawn/hit-tested in — self-inverse, so
     *  the same call converts either direction. Identity when not flipped. */
    private int flip(int i) { return flipped ? 7 - i : i; }

    /** The largest side the board may take; 0 for the full width it is given. */
    private int maxSide;

    void setMaxSide(int px) {
        if (px == maxSide) return;
        maxSide = px;
        post(this::requestLayout);
    }

    @Override protected void onMeasure(int wSpec, int hSpec) {
        int width = MeasureSpec.getSize(wSpec);
        if (maxSide > 0) width = Math.min(width, maxSide);
        setMeasuredDimension(width, width);
    }

    /** Gutter reserved for the a-h / 1-8 edge labels, on all four sides equally so the
     *  checkerboard itself stays a centered square inside this (also square) view instead of
     *  hugging one corner — zero when coordinates are hidden, so the board then fills the
     *  whole view with no dead space at all. */
    private float margin() {
        return Config.getChessShowCoords(host) ? UiKit.dp(host, 20) : 0f;
    }

    private float cellSize() {
        return (getWidth() - 2 * margin()) / 8f;
    }

    // The board's own position/castleRights normally only change on the UI thread — but
    // the background analysis thread's pvToSan (formatting an engine line for display) and
    // the double-tap fallback search both temporarily mutate `position` in place and undo
    // it a moment later, same as legalMoves()'s own check-safety probe does live during a
    // draw. Streamed analysis now calls that several times a second, so onDraw's read of
    // `position` racing one of those temporary mutations is what could make a piece flash
    // as missing or misplaced for a frame — this lock keeps a draw and a mutate-then-undo
    // from ever interleaving.
    private final Object positionLock = new Object();

    @Override protected void onDraw(Canvas canvas) {
        super.onDraw(canvas);
        synchronized (positionLock) {
            float margin = margin();
            float cell = cellSize();
            int clipSave = canvas.save();
            RectF boardRect = new RectF(margin, margin, margin + 8 * cell, margin + 8 * cell);
            Path boardClip = new Path();
            boardClip.addRoundRect(boardRect, UiKit.dp(host, 8), UiKit.dp(host, 8), Path.Direction.CW);
            canvas.clipPath(boardClip);
            for (int row = 0; row < 8; row++) for (int col = 0; col < 8; col++) {
                float l = margin + flip(col) * cell, t = margin + flip(row) * cell;
                boolean isLight = ((row + col) & 1) == 0;
                if (boardLightTile != null) {
                    Bitmap tile = isLight ? boardLightTile : boardDarkTile;
                    canvas.drawBitmap(tile, null, new RectF(l, t, l + cell, t + cell), piecePaint);
                } else {
                    paint.setColor(isLight ? light : dark);
                    canvas.drawRect(l, t, l + cell, t + cell, paint);
                }
            }
            drawHints(canvas, margin, margin, cell);
            for (int row = 0; row < 8; row++) for (int col = 0; col < 8; col++) {
                if (position[row][col] != 0 && !(draggingPiece && row == dragRow && col == dragCol)) {
                    drawPiece(canvas, position[row][col], margin + flip(col) * cell, margin + flip(row) * cell, cell);
                }
            }
            drawAnnotations(canvas, margin, margin, cell);
            if (draggingPiece && in(dragRow, dragCol) && position[dragRow][dragCol] != 0) {
                // Hold the piece slightly above the finger, like chess.com, so its destination stays visible.
                drawPiece(canvas, position[dragRow][dragCol], dragX - cell / 2f, dragY - cell * .70f, cell);
            }
            canvas.restoreToCount(clipSave);
            if (Config.getChessShowCoords(host)) {
                coordPaint.setTextSize(UiKit.dp(host, 13));
                coordPaint.setColor(0xFFBDBDBD);
                coordPaint.setTextAlign(Paint.Align.CENTER);
                for (int col = 0; col < 8; col++) canvas.drawText(String.valueOf((char)('a' + col)), margin + (flip(col) + .5f) * cell, margin + 8 * cell + UiKit.dp(host, 15), coordPaint);
                coordPaint.setTextAlign(Paint.Align.RIGHT);
                for (int row = 0; row < 8; row++) canvas.drawText(String.valueOf(8 - row), margin - UiKit.dp(host, 7), margin + (flip(row) + .62f) * cell, coordPaint);
            }
        }
    }

    private void drawHints(Canvas c, float left, float top, float cell) {
        if (selectedRow < 0) return;
        for (int[] move : legalMoves(selectedRow, selectedCol)) {
            float cx = left + (flip(move[1]) + .5f) * cell, cy = top + (flip(move[0]) + .5f) * cell;
            boolean capture = position[move[0]][move[1]] != 0;
            paint.setColor(0x884C4C4C);
            paint.setStyle(capture ? Paint.Style.STROKE : Paint.Style.FILL);
            paint.setStrokeWidth(UiKit.dp(host, 3));
            c.drawCircle(cx, cy, capture ? cell * .34f : cell * .14f, paint);
            paint.setStyle(Paint.Style.FILL);
        }
    }

    /** Every persisted arrow/circle on {@link #current}, plus a live preview while a
     *  long-press-drag is in progress — under the pieces, same as the move-hint dots. */
    private void drawAnnotations(Canvas c, float left, float top, float cell) {
        int color = withAlpha(ANNOTATION_COLOR, 0xB0);
        for (Annotation a : current.annotations) {
            drawOneAnnotation(c, left, top, cell, a.fromRow, a.fromCol, a.toRow, a.toCol, color);
        }
        if (annotating) {
            boolean dragged = Math.abs(annotateX - downX) > UiKit.dp(host, 8)
                    || Math.abs(annotateY - downY) > UiKit.dp(host, 8);
            int previewColor = withAlpha(ANNOTATION_COLOR, 0xA0);
            if (dragged) {
                float fx = left + (flip(annotateCol) + .5f) * cell, fy = top + (flip(annotateRow) + .5f) * cell;
                paint.setColor(previewColor);
                // Following the raw finger position, not snapped to a square center — no
                // destination inset here, unlike a committed arrow's fixed square-to-square one.
                drawArrow(c, fx, fy, annotateX, annotateY, cell);
            } else {
                float cx = left + (flip(annotateCol) + .5f) * cell, cy = top + (flip(annotateRow) + .5f) * cell;
                paint.setColor(previewColor);
                paint.setStyle(Paint.Style.STROKE);
                paint.setStrokeWidth(cell * .09f);
                c.drawCircle(cx, cy, cell * .42f, paint);
                paint.setStyle(Paint.Style.FILL);
            }
        }
    }

    private void drawOneAnnotation(Canvas c, float left, float top, float cell,
                                   int fromRow, int fromCol, int toRow, int toCol, int color) {
        float fx = left + (flip(fromCol) + .5f) * cell, fy = top + (flip(fromRow) + .5f) * cell;
        if (fromRow == toRow && fromCol == toCol) {
            paint.setColor(color);
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(cell * .09f);
            c.drawCircle(fx, fy, cell * .42f, paint);
            paint.setStyle(Paint.Style.FILL);
            return;
        }
        float tx = left + (flip(toCol) + .5f) * cell, ty = top + (flip(toRow) + .5f) * cell;
        // Stops short of the destination square's own center — chessground's own arrowMargin
        // (~10/64 of a square), so the head doesn't sit dead-center on top of a piece there.
        float dx = tx - fx, dy = ty - fy;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len > 1) {
            float margin = cell * .16f;
            tx -= dx / len * margin;
            ty -= dy / len * margin;
        }
        paint.setColor(color);
        drawArrow(c, fx, fy, tx, ty, cell);
    }

    /** A shaft + triangular head from ({@code fx},{@code fy}) to ({@code tx},{@code ty}) —
     *  {@link Paint#setColor} is the caller's job; this only touches style/stroke/cap. Sized
     *  off chessground's own ratios: a shaft ~0.15 of a square wide, and a short, blunt head
     *  (wider than it is long — 3:4 length:width — not a thin needle-shaped dart). */
    private void drawArrow(Canvas c, float fx, float fy, float tx, float ty, float cell) {
        float dx = tx - fx, dy = ty - fy;
        float len = (float) Math.sqrt(dx * dx + dy * dy);
        if (len < 1) return;
        float ux = dx / len, uy = dy / len;
        float headLen = cell * .30f, headWidth = cell * .40f;
        float shaftEndX = tx - ux * headLen * .85f, shaftEndY = ty - uy * headLen * .85f;
        paint.setStyle(Paint.Style.FILL);
        paint.setStrokeWidth(cell * .15f);
        paint.setStrokeCap(Paint.Cap.ROUND);
        c.drawLine(fx, fy, shaftEndX, shaftEndY, paint);
        float px = -uy, py = ux;
        Path path = new Path();
        path.moveTo(tx, ty);
        path.lineTo(tx - ux * headLen + px * headWidth / 2, ty - uy * headLen + py * headWidth / 2);
        path.lineTo(tx - ux * headLen - px * headWidth / 2, ty - uy * headLen - py * headWidth / 2);
        path.close();
        c.drawPath(path, paint);
    }

    private static int withAlpha(int color, int alpha) {
        return (color & 0x00FFFFFF) | (alpha << 24);
    }

    private void drawPiece(Canvas c, char piece, float x, float y, float size) {
        boolean white = Character.isUpperCase(piece);
        String key = (white ? "w" : "b") + Character.toLowerCase(piece);
        Bitmap bitmap = load(key);
        if (bitmap != null) {
            float inset = size * .06f;
            c.drawBitmap(bitmap, null, new RectF(x + inset, y + inset, x + size - inset, y + size - inset), piecePaint);
            return;
        }
        String glyph = white ? "♔♕♖♗♘♙" : "♚♛♜♝♞♟";
        char type = Character.toUpperCase(piece);
        int index = type == 'K' ? 0 : type == 'Q' ? 1 : type == 'R' ? 2 : type == 'B' ? 3 : type == 'N' ? 4 : 5;
        textPaint.setTextAlign(Paint.Align.CENTER);
        textPaint.setTextSize(size * .77f);
        textPaint.setColor(white ? 0xFFF5F0DE : 0xFF111214);
        textPaint.setShadowLayer(1.5f, 0, 1, white ? 0xFF555555 : 0xFFBDBDBD);
        c.drawText(String.valueOf(glyph.charAt(index)), x + size / 2f, y + size * .76f, textPaint);
        textPaint.clearShadowLayer();
    }

    private Bitmap load(String key) {
        if (pieceTheme.equals("fritz")) return null; // Fritz SVGs fall back to the matching serif silhouette.
        String cacheKey = pieceTheme + "/" + key;
        if (images.containsKey(cacheKey)) return images.get(cacheKey);
        Bitmap image = null;
        try (InputStream in = host.getAssets().open("chess_theme/pieces/" + pieceTheme + "/" + key + ".png")) {
            image = BitmapFactory.decodeStream(in);
        } catch (Exception ignored) { }
        images.put(cacheKey, image);
        return image;
    }

    @Override public boolean onTouchEvent(android.view.MotionEvent event) {
        float margin = margin(), cell = cellSize();
        doubleTap.onTouchEvent(event);
        // A cancelled gesture (the enclosing ScrollView / section swiper took it over) and a
        // second finger (pinch) both used to fall straight through with the pending long-press
        // still queued — it fired later with no finger down and left a live blue circle
        // sitting on whatever square the first touch had landed on.
        int maskedAction = event.getActionMasked();
        if (maskedAction == android.view.MotionEvent.ACTION_CANCEL
                || maskedAction == android.view.MotionEvent.ACTION_POINTER_DOWN) {
            gestureHandler.removeCallbacks(armAnnotate);
            annotating = false;
            draggingPiece = false;
            dragRow = dragCol = -1;
            gestureDead = true; // ignore the rest of this touch (a lone pointer's later MOVE/UP)
            invalidate();
            return true;
        }
        if (event.getAction() == android.view.MotionEvent.ACTION_DOWN) {
            gestureDead = false;
            downX = event.getX(); downY = event.getY();
            dragCol = flip((int) ((downX - margin) / cell)); dragRow = flip((int) ((downY - margin) / cell));
            annotating = false;
            gestureHandler.removeCallbacks(armAnnotate);
            // Armed only if the finger is still down, unmoved, past LONG_PRESS_MS — a quick
            // tap or an immediate drag (piece move) cancels this below, in ACTION_MOVE/UP,
            // before it ever fires. Never armed on a square the player is plainly trying to
            // move to (the selected piece's legal target) — a slow tap there used to draw a
            // stray circle instead of making the move — nor, in a puzzle, on one of their own
            // pieces (a slow grab-and-drag is a move, not a markup gesture).
            boolean intendsMove = in(dragRow, dragCol)
                    && ((selectedRow >= 0 && isLegalTarget(dragRow, dragCol))
                    || (puzzleMode && position[dragRow][dragCol] != 0
                        && Character.isUpperCase(position[dragRow][dragCol]) == whiteTurn));
            if (in(dragRow, dragCol) && !intendsMove) gestureHandler.postDelayed(armAnnotate, LONG_PRESS_MS);
            boolean grabbedPiece = gameOverText == null && in(dragRow, dragCol) && position[dragRow][dragCol] != 0
                    && Character.isUpperCase(position[dragRow][dragCol]) == whiteTurn;
            if (grabbedPiece) {
                selectedRow = dragRow; selectedCol = dragCol;
                invalidate(); // Selection never tints pieces; it only reveals move dots.
            }
            // Only steal the gesture from the enclosing scroll/swiper when there's an actual
            // piece to drag — a plain tap (destination square, empty square) stays small
            // enough that neither ScrollView nor the section swiper would intercept it anyway.
            if (grabbedPiece) getParent().requestDisallowInterceptTouchEvent(true);
            return true;
        }
        if (gestureDead) return true;
        if (event.getAction() == android.view.MotionEvent.ACTION_MOVE) {
            if (annotating) {
                annotateX = event.getX(); annotateY = event.getY();
                invalidate();
                return true;
            }
            // Any real movement means this is a drag or a swipe, never a long-press-in-place.
            if (Math.abs(event.getX() - downX) > UiKit.dp(host, 8)
                    || Math.abs(event.getY() - downY) > UiKit.dp(host, 8)) {
                gestureHandler.removeCallbacks(armAnnotate);
            }
            if (in(dragRow, dragCol) && selectedRow == dragRow && selectedCol == dragCol
                    && (Math.abs(event.getX() - downX) > UiKit.dp(host, 8)
                    || Math.abs(event.getY() - downY) > UiKit.dp(host, 8))) {
                gestureHandler.removeCallbacks(armAnnotate); // a real, fast drag - not a long-press
                draggingPiece = true;
                dragX = event.getX(); dragY = event.getY();
                invalidate();
            }
            return true;
        }
        if (event.getAction() != android.view.MotionEvent.ACTION_UP) return true;
        gestureHandler.removeCallbacks(armAnnotate);
        int col = flip((int) ((event.getX() - margin) / cell)), row = flip((int) ((event.getY() - margin) / cell));
        if (annotating) {
            boolean draggedForArrow = Math.abs(event.getX() - downX) > UiKit.dp(host, 8)
                    || Math.abs(event.getY() - downY) > UiKit.dp(host, 8);
            if (in(row, col)) {
                if (draggedForArrow && (row != annotateRow || col != annotateCol)) {
                    commitAnnotation(annotateRow, annotateCol, row, col);
                } else {
                    commitAnnotation(annotateRow, annotateCol, annotateRow, annotateCol); // a circle
                }
            }
            annotating = false;
            selectedRow = selectedCol = -1;
            dragRow = dragCol = -1;
            draggingPiece = false;
            invalidate();
            return true;
        }
        if (!in(row, col)) {
            dragRow = dragCol = -1;
            draggingPiece = false;
            invalidate();
            return true;
        }
        boolean dragged = Math.abs(event.getX() - downX) > UiKit.dp(host, 8)
                || Math.abs(event.getY() - downY) > UiKit.dp(host, 8);
        if (selectedRow >= 0 && isLegalTarget(row, col)) {
            playPlayerMove(selectedRow, selectedCol, row, col);
        } else if (!dragged && position[row][col] != 0
                && Character.isUpperCase(position[row][col]) == whiteTurn) {
            selectedRow = row; selectedCol = col;
        } else if (!dragged) {
            selectedRow = selectedCol = -1;
        }
        dragRow = dragCol = -1;
        draggingPiece = false;
        invalidate();
        return true;
    }

    /** Fires {@link #LONG_PRESS_MS} after ACTION_DOWN if the finger is still down and hasn't
     *  moved past touch slop (ACTION_MOVE/UP both cancel it first otherwise) — from here on,
     *  this touch draws an arrow/circle instead of whatever the down event's own
     *  {@code grabbedPiece} check queued it up for. */
    private void onLongPressArm() {
        if (gestureDead || !in(dragRow, dragCol)) return; // finger already gone or gesture cancelled
        annotating = true;
        annotateRow = dragRow; annotateCol = dragCol;
        annotateX = downX; annotateY = downY;
        selectedRow = selectedCol = -1; // annotating, not selecting a piece to move
        invalidate();
    }

    /** Records one arrow ({@code fromRow/Col != toRow/Col}) or circle (same square) on
     *  {@link #current} — drawing the exact same one again removes it. */
    private void commitAnnotation(int fromRow, int fromCol, int toRow, int toCol) {
        List<Annotation> list = current.annotations;
        for (int i = 0; i < list.size(); i++) {
            Annotation a = list.get(i);
            if (a.fromRow == fromRow && a.fromCol == fromCol && a.toRow == toRow && a.toCol == toCol) {
                list.remove(i); // drawing the exact same one again removes it
                invalidate();
                return;
            }
        }
        list.add(new Annotation(fromRow, fromCol, toRow, toCol));
        invalidate();
    }

    /** The status row's "clear" icon — every arrow/circle on the displayed position. */
    void clearAnnotations() {
        current.annotations.clear();
        invalidate();
    }

    boolean whiteToMove() { return whiteTurn; }
    int cursor() { return current.ply(); }
    /** How many plies the permanent mainline (whichever move was played first at every
     *  fork, {@code children.get(0)}) runs to in total — a simple, single number for
     *  callers (like the Workspace panel's compact status line) that don't render the
     *  branch tree itself. */
    int totalMoves() { return mainTip(root).ply(); }
    /** Null while play can continue from the displayed position; otherwise "Checkmate —
     *  White/Black wins" or "Stalemate — draw". */
    String gameOverText() { return gameOverText; }

    private void updateGameOverStatus() {
        if (hasAnyLegalMove(whiteTurn)) {
            gameOverText = null;
        } else if (isKingInCheck(whiteTurn)) {
            gameOverText = "Checkmate - " + (whiteTurn ? "Black" : "White") + " wins";
        } else {
            gameOverText = "Stalemate - draw";
        }
    }

    /** Walks forward from {@code from} via {@code children.get(0)} — the move first recorded
     *  at every fork, permanently, since a later branch is always appended, never inserted —
     *  until a node with no children. */
    private MoveNode mainTip(MoveNode from) {
        MoveNode n = from;
        while (!n.children.isEmpty()) n = n.children.get(0);
        return n;
    }

    /** SAN moves from root to {@link #current} — the branch actually on screen right now,
     *  as opposed to {@link #mainlineSans()}'s permanent first-recorded line. Used for
     *  anything that should track the live position (opening classification) rather than
     *  the game's eventual PGN export. */
    List<String> currentLineSans() {
        java.util.ArrayDeque<String> out = new java.util.ArrayDeque<>();
        MoveNode n = current;
        while (n != null && n.parent != null) { out.addFirst(n.san); n = n.parent; }
        return new ArrayList<>(out);
    }

    /** The permanent mainline's SAN moves in order, root to tip — what PGN export writes as
     *  the game's movetext. Deliberately just the mainline: PGN's own variation syntax
     *  would be needed to also carry recorded sidelines, which is more than a "save my
     *  game" export needs right now. */
    List<String> mainlineSans() {
        List<String> out = new ArrayList<>();
        MoveNode n = root;
        while (!n.children.isEmpty()) { n = n.children.get(0); out.add(n.san); }
        return out;
    }

    /** Records the imported/pasted game's own PGN result, for {@link #pgnResult} to prefer
     *  over its own checkmate/stalemate guess — {@code null} or empty (no "Result" tag, or
     *  it was PGN's own "?"/"*" placeholder) is treated as "still open", same as never
     *  having called this at all. Cleared back to that by {@link #resetToStartPosition}
     *  (and so by {@link #loadSanMovesAsync}, which calls it first), so calling this is always
     *  the caller's job to do again after loading a game whose result it actually knows. */
    void setKnownResult(String result) {
        knownResult = (result == null || result.isEmpty() || result.equals("?")) ? "*" : result;
    }

    /** The PGN Result tag for the mainline's own ending: the imported/pasted game's own
     *  recorded result if {@link #setKnownResult} was told one, else "*" (still open, or the
     *  board isn't currently sitting at the mainline's tip so there's nothing decisive to
     *  read) unless {@code current} is actually there and {@link #gameOverText} says a game
     *  played out live here just ended. */
    String pgnResult() {
        if (!knownResult.equals("*")) return knownResult;
        if (current != mainTip(root) || gameOverText == null) return "*";
        if (gameOverText.startsWith("Checkmate")) {
            return gameOverText.contains("White wins") ? "1-0" : "0-1";
        }
        return "1/2-1/2";
    }

    void first() { restoreNode(root); }
    void previous() { if (current.parent != null) restoreNode(current.parent); }
    void next() { if (!current.children.isEmpty()) restoreNode(current.children.get(0)); }
    void last() { restoreNode(mainTip(current)); }

    /** The position on screen right now — the moves grid compares nodes against this by
     *  identity to decide which one (main line or inside a variation) to highlight, rather
     *  than by ply number: two different nodes can share a ply number once a branch exists. */
    MoveNode currentNode() { return current; }

    /** Jumps straight to any node in the tree — the move list uses this to jump into a
     *  variation, or back to a point on the mainline, from a single tap. Never reshapes the
     *  tree itself: the permanent mainline stays exactly where it was, so a variation
     *  looked at this way doesn't get promoted into it. */
    void jumpToNode(MoveNode node) { restoreNode(node); }

    /** Deletes {@code node} and everything recorded after it — a long-pressed move's
     *  "Delete" action. Refuses on the root (nothing to delete). If the board was showing
     *  {@code node} or anything inside it, it falls back to {@code node}'s parent, the
     *  nearest position that still exists. */
    void deleteNode(MoveNode node) {
        if (node.parent == null) return;
        MoveNode parent = node.parent;
        boolean movingCurrent = false;
        for (MoveNode n = current; n != null; n = n.parent) {
            if (n == node) { movingCurrent = true; break; }
        }
        parent.children.remove(node);
        if (movingCurrent) {
            restoreNode(parent);
        } else {
            onChanged.run(); // tree changed under a still-valid `current` - just re-render the grid
        }
    }

    /** Swaps {@code node} into {@code children.get(0)} of its own parent — a long-pressed
     *  variation's "Promote to mainline" action. Only reorders that one fork: since the
     *  moves grid only ever offers this on a variation hanging directly off an
     *  already-mainline node, that's enough for the whole subtree to become reachable from
     *  the root along {@code children.get(0)}. */
    void promoteToMainline(MoveNode node) {
        MoveNode parent = node.parent;
        if (parent == null) return;
        parent.children.remove(node);
        parent.children.add(0, node);
        onChanged.run();
    }

    /** One line for the moves grid: the nodes for plies {@code startPly}, {@code startPly+1}
     *  ... in order — either the permanent mainline (always the same nodes, regardless of
     *  where {@link #current} is) or a dimmed alternate branching
     *  off some ply of it. */
    static final class DisplayLine {
        final int startPly;
        final List<MoveNode> nodes;
        DisplayLine(int startPly, List<MoveNode> nodes) {
            this.startPly = startPly; this.nodes = nodes;
        }
    }

    /** The permanent mainline (root to {@link #mainTip}, always the same nodes) plus, at
     *  every ply along it, any sibling variation recorded there instead, each flattened to
     *  its own tip the same way. Rendering never reshapes
     *  this: looking at a variation only moves {@link #current}, which line is "the main
     *  row" never changes. */
    List<DisplayLine> displayLines() {
        List<MoveNode> mainPath = new ArrayList<>();
        for (MoveNode n = root; !n.children.isEmpty(); ) {
            n = n.children.get(0);
            mainPath.add(n);
        }

        List<DisplayLine> out = new ArrayList<>();
        if (!mainPath.isEmpty()) out.add(new DisplayLine(1, mainPath));

        MoveNode onPath = root;
        int ply = 1;
        for (MoveNode step : mainPath) {
            for (MoveNode sibling : onPath.children) {
                if (sibling == step) continue;
                List<MoveNode> line = new ArrayList<>();
                line.add(sibling);
                MoveNode tip = sibling;
                while (!tip.children.isEmpty()) { tip = tip.children.get(0); line.add(tip); }
                out.add(new DisplayLine(ply, line));
            }
            onPath = step;
            ply++;
        }
        return out;
    }

    /** Moves the board to {@code node} and refreshes everything that depends on the
     *  displayed position. Doesn't touch the tree — see {@link #jumpToNode}. */
    private void restoreNode(MoveNode node) {
        boardGeneration++;
        // The analysis thread's pvToSan plays a line out on `position` and undoes it a moment
        // later, under positionLock. Swapping the array in between would make its undo write
        // the old line's squares onto this new board (a piece vanishing, or a stray one), so
        // the swap waits for any such excursion to finish.
        synchronized (positionLock) {
            current = node;
            position = copy(node.board);
            whiteTurn = node.whiteTurn;
            castleRights = node.castleRights;
        }
        selectedRow = selectedCol = -1;
        updateGameOverStatus();
        // Suppressed during loadSanMoves's replay (see bulkLoading) — a move already in the
        // tree lands here via commitMove's own reuse-existing-child branch, and firing a
        // full engine analysis request for every one of those, mid-replay, is the same
        // wasted-Stockfish-searches problem commitMove's own guard below exists for.
        if (!bulkLoading) {
            onChanged.run();
            requestAnalysis();
        }
        invalidate();
    }

    /** The one entry point for a move the player chose (tap, drag or double-tap): outside
     *  puzzle mode — or once solved, when the board is free-play again — it just commits;
     *  in an unsolved puzzle it's checked against the solution first, and a correct one is
     *  followed by the opponent's auto-played reply. Double-tap used to call
     *  {@link #commitMove} directly, skipping both the check and the reply, which is why a
     *  double-tapped move never got answered and the player then had to play the
     *  opponent's side by hand. */
    private void playPlayerMove(int fromRow, int fromCol, int toRow, int toCol) {
        if (puzzleMode && !puzzleSolved) {
            if (!matchesPuzzleMove(fromRow, fromCol, toRow, toCol)) {
                selectedRow = selectedCol = -1;
                if (onPuzzleWrongMove != null) onPuzzleWrongMove.run();
                return;
            }
            commitMove(fromRow, fromCol, toRow, toCol);
            advancePuzzleAfterPlayerMove();
        } else {
            commitMove(fromRow, fromCol, toRow, toCol);
        }
    }

    // Guards against a second double-tap firing while Stockfish is still answering the
    // first one — the board state a stale answer was computed against may no longer exist.
    private boolean thinkingAboutDoubleTap;

    /** Double-tapping an empty square or an enemy piece (no piece selected first) auto-plays
     *  it: find every piece of the side to move that can legally reach that square, and if
     *  there's only one, just make the move — mirrors how a drag-drop never needs to search
     *  candidates because the dragged piece already pins the origin; here the double-tap
     *  itself pins the destination, so the search runs backwards from it instead. When more
     *  than one piece qualifies, this is ChessBase's real "Heumas" move: it hands the bundled
     *  Stockfish exactly those candidates as {@code searchmoves} and plays whichever one the
     *  engine judges best, off the UI thread so a deep search never freezes the board; the
     *  local material-only search only ever runs as a fallback if the engine can't answer. */
    private boolean handleDoubleTap(android.view.MotionEvent e) {
        if (gameOverText != null || thinkingAboutDoubleTap) return false;
        float margin = margin(), cell = cellSize();
        int col = flip((int) ((e.getX() - margin) / cell)), row = flip((int) ((e.getY() - margin) / cell));
        if (!in(row, col)) return false;
        char occupant = position[row][col];
        if (occupant != 0 && Character.isUpperCase(occupant) == whiteTurn) return false;
        List<int[]> candidates = candidatesFor(row, col);
        if (candidates.isEmpty()) return false;
        if (candidates.size() == 1) {
            selectedRow = selectedCol = -1;
            playPlayerMove(candidates.get(0)[0], candidates.get(0)[1], row, col);
            invalidate();
            return true;
        }
        askStockfish(candidates, row, col);
        return true;
    }

    // A fixed time budget keeps a double-tap's latency predictable no matter how
    // tactically messy the position is, unlike a fixed depth which can balloon on sharp
    // positions with many checks/captures to look through.
    private static final int STOCKFISH_MOVETIME_MS = 80;

    private void askStockfish(List<int[]> candidates, int toRow, int toCol) {
        thinkingAboutDoubleTap = true;
        String fen = toFen();
        int gen = boardGeneration;
        List<String> uciMoves = new ArrayList<>();
        for (int[] from : candidates) uciMoves.add(uciMove(from[0], from[1], toRow, toCol));
        new Thread(() -> {
            int[] chosen = null;
            try {
                String best = StockfishEngine.get(host).bestOf(fen, uciMoves, STOCKFISH_MOVETIME_MS);
                if (best != null) chosen = candidates.get(uciMoves.indexOf(best));
            } catch (Exception ignored) {
                // No engine available (process failed to start, wrong ABI, etc.) — the
                // local heuristic below still gives a real, defensible answer.
            }
            // heumasPick's negamax search temporarily mutates the live position same as
            // pvToSan does — same lock, same reason (only reached when Stockfish itself
            // couldn't be asked).
            int[] picked = chosen;
            if (picked == null) {
                synchronized (positionLock) {
                    picked = heumasPick(candidates, toRow, toCol);
                }
            }
            int[] fallback = picked;
            host.runOnUiThread(() -> {
                thinkingAboutDoubleTap = false;
                if (gen != boardGeneration) return; // board moved on while Stockfish was thinking
                selectedRow = selectedCol = -1;
                playPlayerMove(fallback[0], fallback[1], toRow, toCol);
                invalidate();
            });
        }).start();
    }

    /** Current position as a FEN piece-placement + side-to-move + castling string. En
     *  passant is always "-" since this board never tracks it as a move option, and the
     *  half-move/full-move counters are rough — neither affects which move Stockfish
     *  prefers at these shallow, searchmoves-restricted depths. */
    private String toFen() {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < 8; r++) {
            int empty = 0;
            for (int c = 0; c < 8; c++) {
                char p = position[r][c];
                if (p == 0) { empty++; continue; }
                if (empty > 0) { sb.append(empty); empty = 0; }
                sb.append(p);
            }
            if (empty > 0) sb.append(empty);
            if (r < 7) sb.append('/');
        }
        sb.append(whiteTurn ? " w " : " b ");
        String castling = "" + ((castleRights & 1) != 0 ? "K" : "") + ((castleRights & 2) != 0 ? "Q" : "")
                + ((castleRights & 4) != 0 ? "k" : "") + ((castleRights & 8) != 0 ? "q" : "");
        sb.append(castling.isEmpty() ? "-" : castling);
        sb.append(" - 0 ").append((current.ply() / 2) + 1);
        return sb.toString();
    }

    private String uciMove(int fromRow, int fromCol, int toRow, int toCol) {
        char moving = position[fromRow][fromCol];
        boolean promotes = Character.toUpperCase(moving) == 'P' && (toRow == 0 || toRow == 7);
        return coordinate(fromRow, fromCol) + coordinate(toRow, toCol) + (promotes ? "q" : "");
    }

    private static final int ANALYSIS_PLIES = 10;

    /** Kicks off a background evaluation of the position now on screen and updates
     *  {@link #engineSummary} (re-running {@code onChanged} so the host redraws its status
     *  line) every time the search reports a deeper result, not just once at the very end —
     *  Stockfish's iterative deepening reports depth 1, then 2, then 3 and so on, so this
     *  paints something within a fraction of a second and keeps sharpening it for as long
     *  as the position stays on screen, rather than showing nothing for the whole 1-2s
     *  budget. Stale updates — the position has since moved on again — are simply dropped.
     *  Depth and line count come from {@link Config} so the settings screen can change them
     *  live. */
    void requestAnalysis() {
        int generation = ++analysisGeneration;
        String fen = toFen();
        int depth = Config.getChessEngineDepth(host);
        int lines = Config.getChessAnalysisLines(host);
        // A burst of moves played faster than one analysis takes (each up to
        // ANALYSIS_MOVETIME_CAP_MS) used to queue up behind each other with no way to cut one
        // short — every stale request ran to its full movetime, discarded on arrival by the
        // generation check below, before the position actually on screen got a turn; playing
        // 5 quick moves could mean 5+ seconds before the engine even started on the last one.
        // StockfishEngine.stop() sends UCI's own "stop" so whatever's currently running
        // (if anything) wraps up immediately instead. Off the UI thread, same as the actual
        // analysis call — getAnalysis() itself blocks on process I/O the first time it creates
        // the engine.
        new Thread(() -> {
            try {
                StockfishEngine.getAnalysis(host).stop();
            } catch (Exception ignored) { }
        }).start();
        new Thread(() -> {
            try {
                List<StockfishEngine.Analysis> result =
                        StockfishEngine.getAnalysis(host).analyzeMultiPv(fen, depth, lines,
                                partial -> paintAnalysis(generation, partial, lines));
                paintAnalysis(generation, result, lines);
            } catch (Exception ignored) {
                // No engine available — engineSummary just stays whatever it last was
                // (empty on a fresh position), same as before.
            }
        }).start();
    }

    private void paintAnalysis(int generation, List<StockfishEngine.Analysis> analysis, int lines) {
        List<String> summary = formatAnalysis(analysis);
        // Padded to exactly `lines` rows (blank ones for candidates the search hasn't found
        // yet at this depth) so the engine-line block's height never fluctuates as they fill
        // in — an early depth showing only line 1 would otherwise collapse the still-empty
        // rows, which shrinks the fixed-rows block, which resizes the board: a visible
        // horizontal jump every time a variation count changed.
        while (summary.size() < lines) summary.add("");
        host.runOnUiThread(() -> {
            if (generation != analysisGeneration) return;
            engineSummary = summary;
            onAnalysisChanged.run();
        });
    }

    private List<String> formatAnalysis(List<StockfishEngine.Analysis> lines) {
        List<String> out = new ArrayList<>();
        if (lines == null) return out;
        for (StockfishEngine.Analysis a : lines) {
            if (a.pvUci.isEmpty()) continue;
            String evalText;
            if (a.mateIn != null) {
                // UCI's mate count is relative to the side to move; flip it to White's
                // perspective the same way the centipawn score is flipped below.
                evalText = "#" + (whiteTurn ? a.mateIn : -a.mateIn);
            } else if (a.scoreCp != null) {
                int cp = whiteTurn ? a.scoreCp : -a.scoreCp;
                evalText = (cp >= 0 ? "+" : "") + String.format("%.2f", cp / 100.0);
            } else {
                continue;
            }
            // Depth padded to a fixed width — "d2" is a character narrower than "d12", so
            // without it the move sequence after it visibly shifts left/right as the
            // (progressively streamed) search goes from single- to double-digit depth.
            out.add(evalText + " d" + String.format("%-2d", a.depth) + "  " + pvToSan(a.pvUci));
        }
        return out;
    }

    /** Renders a UCI principal variation ("e2e4 e7e5 g1f3") as SAN ("e4 e5 Nf3") by actually
     *  replaying it move by move on the live board — reusing the same {@link #sanFor} that
     *  real moves use, so disambiguation, captures and check aren't reimplemented a second
     *  time for the analysis panel — then undoing every move so the displayed board is never
     *  affected by a line that was only ever meant to be read, not played. Capped at
     *  {@link #ANALYSIS_PLIES}; Stockfish's mainline can run far longer than that. */
    private String pvToSan(List<String> pvUci) {
        // Called from the background analysis thread — everything here temporarily mutates
        // the live `position`/`castleRights` fields (via rawApply/rawUndo and sanFor's own
        // legalMoves probing), so it has to hold the same lock onDraw does.
        synchronized (positionLock) {
            List<UndoInfo> undos = new ArrayList<>();
            List<int[]> squares = new ArrayList<>();
            StringBuilder sb = new StringBuilder();
            int plies = Math.min(pvUci.size(), ANALYSIS_PLIES);
            // the PV picks up right after the position on screen; +1 more when the root position
            // has Black to move (a puzzle cut from mid-game), so parity matches the moves grid
            int ply = current.ply() + 1 + (root.whiteTurn ? 0 : 1);
            for (int i = 0; i < plies; i++) {
                String mv = pvUci.get(i);
                if (mv.length() < 4) break;
                int fromCol = mv.charAt(0) - 'a', fromRow = 8 - (mv.charAt(1) - '0');
                int toCol = mv.charAt(2) - 'a', toRow = 8 - (mv.charAt(3) - '0');
                if (!in(fromRow, fromCol) || !in(toRow, toCol)) break;
                char moving = position[fromRow][fromCol];
                if (moving == 0) break;
                char captured = position[toRow][toCol];
                boolean castle = Character.toUpperCase(moving) == 'K' && Math.abs(toCol - fromCol) == 2;
                boolean promotes = Character.toUpperCase(moving) == 'P' && (toRow == 0 || toRow == 7);
                String san = castle ? (toCol > fromCol ? "O-O" : "O-O-O")
                        : sanFor(moving, fromRow, fromCol, toRow, toCol, captured != 0, promotes);
                // Numbered the same way the move list is ("1. e4 e5 2. Nf3 Nc6"), continuing
                // from whatever move number the displayed position is actually at rather than
                // always restarting at 1 — this is a continuation from here, not a new game.
                boolean whiteMove = (ply % 2) == 1;
                int moveNum = (ply + 1) / 2;
                if (whiteMove) {
                    if (i > 0) sb.append(' ');
                    sb.append(moveNum).append('.');
                } else if (i == 0) {
                    sb.append(moveNum).append("...");
                } else {
                    sb.append(' ');
                }
                sb.append(san);
                undos.add(rawApply(fromRow, fromCol, toRow, toCol));
                squares.add(new int[]{fromRow, fromCol, toRow, toCol});
                ply++;
            }
            for (int i = undos.size() - 1; i >= 0; i--) {
                int[] sq = squares.get(i);
                rawUndo(sq[0], sq[1], sq[2], sq[3], undos.get(i));
            }
            return sb.toString();
        }
    }

    /** How many plies deep a candidate is actually searched before picking a winner — our
     *  move plus this many more replies, mirroring ChessBase's own "Heumas Ply" search-depth
     *  setting rather than a fixed, unadjustable heuristic. Only used as a fallback when the
     *  bundled Stockfish process itself couldn't be reached. */
    private static final int HEUMAS_PLY = 2;
    private static final int MATE_SCORE = 100000;

    /** Picks a single winner among two or more legal candidates for the same destination by
     *  actually playing each one out and searching {@link #HEUMAS_PLY} plies of replies —
     *  whichever leaves the best material result for the mover after the opponent answers
     *  as strongly as possible wins. Board order (top-left to bottom-right) breaks any
     *  leftover tie, so a double-tap always commits to exactly one piece. */
    private int[] heumasPick(List<int[]> candidates, int toRow, int toCol) {
        int[] best = null;
        int bestScore = Integer.MIN_VALUE;
        for (int[] from : candidates) {
            boolean movingWhite = Character.isUpperCase(position[from[0]][from[1]]);
            UndoInfo u = rawApply(from[0], from[1], toRow, toCol);
            int score = -negamax(HEUMAS_PLY - 1, !movingWhite);
            rawUndo(from[0], from[1], toRow, toCol, u);
            if (score > bestScore) { bestScore = score; best = from; }
        }
        return best;
    }

    /** Classic negamax: the side to move always picks the reply that's best *for it*, which
     *  is why the recursive call is negated — a good result for the opponent is a bad one
     *  for us. Depth 0 just returns the material count from the mover's own point of view. */
    private int negamax(int depth, boolean white) {
        if (depth <= 0) return (white ? 1 : -1) * materialBalance();
        List<int[]> moves = allLegalMoves(white);
        if (moves.isEmpty()) return isKingInCheck(white) ? -MATE_SCORE : 0;
        int best = Integer.MIN_VALUE;
        for (int[] mv : moves) {
            UndoInfo u = rawApply(mv[0], mv[1], mv[2], mv[3]);
            int score = -negamax(depth - 1, !white);
            rawUndo(mv[0], mv[1], mv[2], mv[3], u);
            if (score > best) best = score;
        }
        return best;
    }

    /** Every legal (from, to) pair for one side, flattened out of the per-piece lookup this
     *  class already does for move dots and SAN disambiguation. */
    private List<int[]> allLegalMoves(boolean white) {
        List<int[]> out = new ArrayList<>();
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            char p = position[r][c];
            if (p == 0 || Character.isUpperCase(p) != white) continue;
            for (int[] mv : legalMoves(r, c)) out.add(new int[]{r, c, mv[0], mv[1]});
        }
        return out;
    }

    private int materialBalance() {
        int score = 0;
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            char p = position[r][c];
            if (p == 0) continue;
            score += Character.isUpperCase(p) ? pieceValue(p) : -pieceValue(p);
        }
        return score;
    }

    /** Everything {@link #rawUndo} needs to put the board back exactly as it was — separate
     *  from {@link GameState} because search needs this thousands of times per double-tap
     *  and can't afford a full board copy each time. */
    private static final class UndoInfo {
        char moving, captured, rookPiece, rookToPrev;
        boolean wasCastle;
        int rookFromCol, rookToCol, prevCastleRights;
    }

    /** Applies a move directly to the live board for search purposes only — same mechanics
     *  as {@link #commitMove} (castling moves the rook too, pawns auto-queen) but skipping
     *  everything about SAN notation and move history that a throwaway search branch never
     *  needs and must instead be undone with {@link #rawUndo}. */
    private UndoInfo rawApply(int fromRow, int fromCol, int toRow, int toCol) {
        UndoInfo u = new UndoInfo();
        u.moving = position[fromRow][fromCol];
        u.captured = position[toRow][toCol];
        u.prevCastleRights = castleRights;
        u.wasCastle = Character.toUpperCase(u.moving) == 'K' && Math.abs(toCol - fromCol) == 2;
        updateCastleRights(u.moving, fromRow, fromCol, u.captured, toRow, toCol);
        position[toRow][toCol] = u.moving;
        position[fromRow][fromCol] = 0;
        if (u.wasCastle) {
            u.rookFromCol = toCol > fromCol ? 7 : 0;
            u.rookToCol = toCol > fromCol ? 5 : 3;
            u.rookPiece = position[toRow][u.rookFromCol];
            u.rookToPrev = position[toRow][u.rookToCol];   // occupied only when a stale line is replayed
            position[toRow][u.rookToCol] = u.rookPiece;
            position[toRow][u.rookFromCol] = 0;
        }
        if (Character.toUpperCase(u.moving) == 'P' && (toRow == 0 || toRow == 7)) {
            position[toRow][toCol] = Character.isUpperCase(u.moving) ? 'Q' : 'q';
        }
        return u;
    }

    private void rawUndo(int fromRow, int fromCol, int toRow, int toCol, UndoInfo u) {
        position[fromRow][fromCol] = u.moving;
        position[toRow][toCol] = u.captured;
        if (u.wasCastle) {
            position[toRow][u.rookFromCol] = u.rookPiece;
            position[toRow][u.rookToCol] = u.rookToPrev;
        }
        castleRights = u.prevCastleRights;
    }

    private int pieceValue(char p) {
        switch (Character.toUpperCase(p)) {
            case 'P': return 1;
            case 'N': case 'B': return 3;
            case 'R': return 5;
            case 'Q': return 9;
            default: return 0;
        }
    }

    /** Every square holding a side-to-move piece whose legal moves include {@code (toRow,toCol)}. */
    private List<int[]> candidatesFor(int toRow, int toCol) {
        List<int[]> out = new ArrayList<>();
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            char p = position[r][c];
            if (p == 0 || Character.isUpperCase(p) != whiteTurn) continue;
            for (int[] mv : legalMoves(r, c)) {
                if (mv[0] == toRow && mv[1] == toCol) { out.add(new int[]{r, c}); break; }
            }
        }
        return out;
    }

    private boolean isLegalTarget(int row, int col) {
        for (int[] target : legalMoves(selectedRow, selectedCol)) {
            if (target[0] == row && target[1] == col) return true;
        }
        return false;
    }

    private void commitMove(int fromRow, int fromCol, int toRow, int toCol) {
        // A real move commits on the UI thread, but the background analysis thread's
        // pvToSan formats OTHER candidate lines by temporarily playing them out on this same
        // `position` array (rawApply/rawUndo) and undoing them a moment later — without this
        // lock, a commit landing in the middle of one of those temporary excursions could
        // read/write mid-mutation state, or have pvToSan's later rawUndo restore the wrong
        // captured piece against the just-committed board, leaving a stray duplicate piece
        // behind (e.g. an old PV's "capture" square never getting its real occupant back).
        // sanFor()'s own legalMoves() probing mutates position too, so the read of `moving`/
        // `captured` through the actual mutation both need to be inside the same lock.
        synchronized (positionLock) {
            char moving = position[fromRow][fromCol];
            char captured = position[toRow][toCol];
            boolean capture = captured != 0;
            boolean castle = Character.toUpperCase(moving) == 'K' && Math.abs(toCol - fromCol) == 2;
            boolean promotes = Character.toUpperCase(moving) == 'P' && (toRow == 0 || toRow == 7);
            String san = castle ? (toCol > fromCol ? "O-O" : "O-O-O")
                    : sanFor(moving, fromRow, fromCol, toRow, toCol, capture, promotes);

            // Replaying a move already recorded here — either simply continuing the line
            // we're on, or stepping back into an existing variation — reuses that node
            // instead of creating a duplicate branch.
            for (MoveNode child : current.children) {
                if (child.san.equals(san)) { restoreNode(child); return; }
            }

            updateCastleRights(moving, fromRow, fromCol, captured, toRow, toCol);
            position[toRow][toCol] = moving;
            position[fromRow][fromCol] = 0;
            if (castle) {
                int rookFrom = toCol > fromCol ? 7 : 0;
                int rookTo = toCol > fromCol ? 5 : 3;
                position[toRow][rookTo] = position[toRow][rookFrom];
                position[toRow][rookFrom] = 0;
            }
            // Automatic queen promotion keeps the offline board playable without a modal.
            if (promotes) {
                position[toRow][toCol] = Character.isUpperCase(moving) ? 'Q' : 'q';
            }
            whiteTurn = !whiteTurn;
            // A genuinely new move from here: append it as a child of `current` rather than
            // truncating whatever was already recorded past this point — a fresh line off
            // the tip becomes the sole (and so permanently mainline) child; one played after
            // going back becomes a new sibling instead, leaving the existing continuation as
            // the moves grid's main row exactly where it was — this only moves `current`,
            // not the tree, so the grid never reflows just because a variation is being
            // looked at.
            MoveNode node = new MoveNode(san, position, whiteTurn, castleRights, current);
            current.children.add(node);
            current = node;
        }
        selectedRow = selectedCol = -1;
        updateGameOverStatus();
        // Suppressed during loadSanMoves's whole-game replay (see bulkLoading) — firing a
        // full engine analysis request per ply there meant a 60-move game queued 60
        // sequential Stockfish searches, all but the last discarded on arrival (the
        // generation guard in paintAnalysis), before the position actually worth analyzing
        // (the one loadSanMoves settles on afterward) got its turn. The single-move paths
        // that still want this every time (touch input, transport buttons, puzzle
        // auto-reply) are unaffected — bulkLoading is only ever true inside that one loop.
        if (!bulkLoading) {
            onChanged.run();
            requestAnalysis();
        }
    }

    private String coordinate(int row, int col) { return "" + (char)('a' + col) + (char)('8' - row); }

    /** Standard algebraic notation for the move about to be made (board not yet mutated). */
    private String sanFor(char moving, int fromRow, int fromCol, int toRow, int toCol,
                           boolean capture, boolean promotes) {
        char type = Character.toUpperCase(moving);
        if (type == 'P') {
            String dest = coordinate(toRow, toCol);
            String san = capture ? (char) ('a' + fromCol) + "x" + dest : dest;
            return promotes ? san + "=Q" : san;
        }
        String letter = type == 'N' ? "N" : type == 'B' ? "B" : type == 'R' ? "R" : type == 'Q' ? "Q" : "K";
        String disambig = "";
        if (type != 'K') {
            boolean sameFile = false, sameRank = false, ambiguous = false;
            for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
                if (r == fromRow && c == fromCol) continue;
                if (position[r][c] != moving) continue;
                for (int[] mv : legalMoves(r, c)) {
                    if (mv[0] == toRow && mv[1] == toCol) {
                        ambiguous = true;
                        if (c == fromCol) sameFile = true;
                        if (r == fromRow) sameRank = true;
                    }
                }
            }
            if (ambiguous) {
                if (!sameFile) disambig = String.valueOf((char) ('a' + fromCol));
                else if (!sameRank) disambig = String.valueOf(8 - fromRow);
                else disambig = coordinate(fromRow, fromCol);
            }
        }
        return letter + disambig + (capture ? "x" : "") + coordinate(toRow, toCol);
    }

    private void updateCastleRights(char moving, int fromRow, int fromCol,
                                    char captured, int toRow, int toCol) {
        if (moving == 'K') castleRights &= ~(1 | 2);
        if (moving == 'k') castleRights &= ~(4 | 8);
        if (moving == 'R' && fromRow == 7 && fromCol == 0) castleRights &= ~2;
        if (moving == 'R' && fromRow == 7 && fromCol == 7) castleRights &= ~1;
        if (moving == 'r' && fromRow == 0 && fromCol == 0) castleRights &= ~8;
        if (moving == 'r' && fromRow == 0 && fromCol == 7) castleRights &= ~4;
        if (captured == 'R' && toRow == 7 && toCol == 0) castleRights &= ~2;
        if (captured == 'R' && toRow == 7 && toCol == 7) castleRights &= ~1;
        if (captured == 'r' && toRow == 0 && toCol == 0) castleRights &= ~8;
        if (captured == 'r' && toRow == 0 && toCol == 7) castleRights &= ~4;
    }

    private char[][] copy(char[][] source) {
        char[][] out = new char[8][8];
        for (int i = 0; i < 8; i++) System.arraycopy(source[i], 0, out[i], 0, 8);
        return out;
    }

    /** One position in the move tree: {@code san} is the move that reached it (null only for
     *  {@link #root}), {@code children} its recorded continuations in the order they were
     *  first played — never reordered, so {@code children.get(0)} is always the permanent
     *  mainline continuation no matter where {@link #current} has since wandered to.
     *  Package-visible, not static: {@link MovesGrid} holds direct
     *  references to nodes (via {@link DisplayLine#nodes}) to jump to on a tap. */
    final class MoveNode {
        final String san;
        final char[][] board;
        final boolean whiteTurn;
        final int castleRights;
        final MoveNode parent;
        final List<MoveNode> children = new ArrayList<>();
        /** Freeform annotation on this move ("Add/Edit comment" in the moves grid's
         *  long-press menu — see {@link ChessBoardView#setComment}), {@code null} when
         *  there isn't one. Persisted through {@link ChessLibrary} and {@link Pgn#write}
         *  export, same as the move's own SAN. */
        String comment;
        /** Arrows/circles drawn on this position (long-press-drag / long-press-release on
         *  the board — see {@link ChessBoardView#commitAnnotation}). Session-only for now:
         *  redraws when navigating back to this node, but isn't yet part of what gets saved
         *  to the library or exported. */
        final List<Annotation> annotations = new ArrayList<>();

        MoveNode(String san, char[][] boardSource, boolean turn, int rights, MoveNode parent) {
            this.san = san;
            this.board = copy(boardSource);
            this.whiteTurn = turn;
            this.castleRights = rights;
            this.parent = parent;
        }

        /** Half-moves from the root to here; 0 for the root itself. */
        int ply() {
            int n = 0;
            for (MoveNode p = this; p.parent != null; p = p.parent) n++;
            return n;
        }
    }

    /** One arrow ({@code fromRow/fromCol != toRow/toCol}) or circle (same square both ends)
     *  drawn on a {@link MoveNode} — always {@link ChessBoardView#ANNOTATION_COLOR}. */
    static final class Annotation {
        final int fromRow, fromCol, toRow, toCol;
        Annotation(int fromRow, int fromCol, int toRow, int toCol) {
            this.fromRow = fromRow; this.fromCol = fromCol;
            this.toRow = toRow; this.toCol = toCol;
        }
        boolean isCircle() { return fromRow == toRow && fromCol == toCol; }
    }

    /** Geometrically legal moves, filtered to drop any that would leave (or put) the
     *  mover's own king in check — a pinned piece can't move off the pin line, and a
     *  king can't step into an attacked square. */
    private List<int[]> legalMoves(int row, int col) {
        // This king-safety probe temporarily writes into the shared `position` array, and it's
        // reached from the UI thread (move dots, taps) as well as the analysis thread (pvToSan
        // -> sanFor) — two probes interleaving used to restore each other's half-applied
        // pieces, leaving a stray/missing piece behind (a king "capturing" on a square it never
        // left, pieces vanishing). Same lock as commitMove / pvToSan's own excursions; the whole
        // method is inside it so even the initial read of `moving` can't see another probe's
        // temporarily-emptied square.
        synchronized (positionLock) {
            char moving = position[row][col];
            if (moving == 0) return new ArrayList<>();
            boolean white = Character.isUpperCase(moving);
            List<int[]> out = new ArrayList<>();
            for (int[] mv : pseudoLegalMoves(row, col)) {
                char captured = position[mv[0]][mv[1]];
                position[mv[0]][mv[1]] = moving;
                position[row][col] = 0;
                boolean safe = !isKingInCheck(white);
                position[row][col] = moving;
                position[mv[0]][mv[1]] = captured;
                if (safe) out.add(mv);
            }
            return out;
        }
    }

    private boolean isKingInCheck(boolean white) {
        char king = white ? 'K' : 'k';
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            if (position[r][c] == king) return isSquareAttacked(r, c, !white);
        }
        return false;
    }

    /** True once the side to move has no legal move left in the current position. */
    private boolean hasAnyLegalMove(boolean white) {
        for (int r = 0; r < 8; r++) for (int c = 0; c < 8; c++) {
            char p = position[r][c];
            if (p != 0 && Character.isUpperCase(p) == white && !legalMoves(r, c).isEmpty()) return true;
        }
        return false;
    }

    private List<int[]> pseudoLegalMoves(int row, int col) {
        List<int[]> out = new ArrayList<>();
        char p = position[row][col]; if (p == 0) return out;
        boolean white = Character.isUpperCase(p); int dir = white ? -1 : 1;
        switch (Character.toUpperCase(p)) {
            case 'P':
                addIfEmpty(out, row + dir, col);
                if (row == (white ? 6 : 1) && position[row + dir][col] == 0) addIfEmpty(out, row + 2 * dir, col);
                addIfEnemy(out, row + dir, col - 1, white); addIfEnemy(out, row + dir, col + 1, white); break;
            case 'N':
                for (int[] d : new int[][]{{-2,-1},{-2,1},{-1,-2},{-1,2},{1,-2},{1,2},{2,-1},{2,1}}) addIfReachable(out, row+d[0], col+d[1], white); break;
            case 'K':
                for (int dr=-1;dr<=1;dr++) for (int dc=-1;dc<=1;dc++) if (dr!=0||dc!=0) addIfReachable(out,row+dr,col+dc,white);
                if (canCastle(white, true)) out.add(new int[]{row, col + 2});
                if (canCastle(white, false)) out.add(new int[]{row, col - 2});
                break;
            case 'B': slide(out,row,col,white,new int[][]{{-1,-1},{-1,1},{1,-1},{1,1}}); break;
            case 'R': slide(out,row,col,white,new int[][]{{-1,0},{1,0},{0,-1},{0,1}}); break;
            case 'Q': slide(out,row,col,white,new int[][]{{-1,-1},{-1,1},{1,-1},{1,1},{-1,0},{1,0},{0,-1},{0,1}}); break;
        }
        return out;
    }
    private void addIfEmpty(List<int[]> out,int r,int c){if(in(r,c)&&position[r][c]==0)out.add(new int[]{r,c});}
    private void addIfEnemy(List<int[]> out,int r,int c,boolean w){if(in(r,c)&&position[r][c]!=0&&Character.isUpperCase(position[r][c])!=w)out.add(new int[]{r,c});}
    private void addIfReachable(List<int[]> out,int r,int c,boolean w){if(in(r,c)&&(position[r][c]==0||Character.isUpperCase(position[r][c])!=w))out.add(new int[]{r,c});}
    private boolean canCastle(boolean white, boolean kingSide) {
        int row = white ? 7 : 0;
        int right = white ? (kingSide ? 1 : 2) : (kingSide ? 4 : 8);
        char king = white ? 'K' : 'k', rook = white ? 'R' : 'r';
        if ((castleRights & right) == 0 || position[row][4] != king) return false;
        int rookCol = kingSide ? 7 : 0;
        if (position[row][rookCol] != rook) return false;
        int from = kingSide ? 5 : 1, to = kingSide ? 6 : 3;
        for (int col = from; col <= to; col++) if (position[row][col] != 0) return false;
        int through = kingSide ? 5 : 3;
        int landing = kingSide ? 6 : 2;
        if (isSquareAttacked(row, 4, !white)
                || isSquareAttacked(row, through, !white)
                || isSquareAttacked(row, landing, !white)) return false;
        return true;
    }

    private boolean isSquareAttacked(int row, int col, boolean byWhite) {
        char pawn = byWhite ? 'P' : 'p';
        int pawnRow = row + (byWhite ? 1 : -1);
        for (int dc : new int[]{-1, 1}) if (in(pawnRow, col + dc) && position[pawnRow][col + dc] == pawn) return true;
        char knight = byWhite ? 'N' : 'n';
        for (int[] d : new int[][]{{-2,-1},{-2,1},{-1,-2},{-1,2},{1,-2},{1,2},{2,-1},{2,1}})
            if (in(row + d[0], col + d[1]) && position[row + d[0]][col + d[1]] == knight) return true;
        char king = byWhite ? 'K' : 'k';
        for (int dr=-1;dr<=1;dr++) for (int dc=-1;dc<=1;dc++)
            if ((dr != 0 || dc != 0) && in(row + dr, col + dc) && position[row + dr][col + dc] == king) return true;
        if (attackedOnRay(row, col, byWhite, new int[][]{{-1,-1},{-1,1},{1,-1},{1,1}}, 'B')) return true;
        return attackedOnRay(row, col, byWhite, new int[][]{{-1,0},{1,0},{0,-1},{0,1}}, 'R');
    }

    private boolean attackedOnRay(int row, int col, boolean byWhite, int[][] dirs, char specialist) {
        char a = byWhite ? specialist : Character.toLowerCase(specialist);
        char q = byWhite ? 'Q' : 'q';
        for (int[] d : dirs) {
            int r = row + d[0], c = col + d[1];
            while (in(r, c)) {
                char piece = position[r][c];
                if (piece != 0) {
                    if (piece == a || piece == q) return true;
                    break;
                }
                r += d[0]; c += d[1];
            }
        }
        return false;
    }
    private void slide(List<int[]> out,int r,int c,boolean w,int[][] ds){for(int[]d:ds){int rr=r+d[0],cc=c+d[1];while(in(rr,cc)){if(position[rr][cc]==0)out.add(new int[]{rr,cc});else{if(Character.isUpperCase(position[rr][cc])!=w)out.add(new int[]{rr,cc});break;}rr+=d[0];cc+=d[1];}}}
    private boolean in(int r,int c){return r>=0&&r<8&&c>=0&&c<8;}
}
