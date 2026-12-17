package uirac;

import java.util.*;
import uirac.Syntax.*;

/** Lexer and recursive-descent parser. Statements end at a newline or a `}`; the prototype reads them without separators. */
public final class Parser {
    private record Tok(String kind, String text, Pos pos, List<Object> parts, int endLine) {   // kind: id, int, str, p (punctuation), eof
        Tok(String kind, String text, Pos pos) { this(kind, text, pos, null, pos.line()); }
    }

    @SuppressWarnings("serial")
    public static final class ParseError extends RuntimeException {
        final transient Diag diag;
        ParseError(Diag d) { super(d.message()); diag = d; }
        public Diag diag() { return diag; }
    }

    private final List<Tok> toks = new ArrayList<>();
    private int i;
    private int line = 1, col = 1;

    /** A `{expr}` inside a string, kept as source text with the position of its first character. */
    private record Embedded(String src, int line, int col) {}

    public static File parse(String src) {
        Parser p = new Parser(src.replace("\r\n", "\n"), 1, 1);
        return p.file();
    }

    private Parser(String s, int line0, int col0) {
        line = line0; col = col0;
        int n = s.length();
        for (int k = 0; k < n; ) {
            char c = s.charAt(k);
            Pos pos = new Pos(line, col);
            if (c == '\n') { line++; col = 1; k++; continue; }
            if (Character.isWhitespace(c)) { col++; k++; continue; }
            if (c == '/' && k + 1 < n && s.charAt(k + 1) == '/') { while (k < n && s.charAt(k) != '\n') k++; continue; }
            boolean raw = c == 'r' && k + 1 < n && s.charAt(k + 1) == '"';
            if (raw || c == '"') { k = string(s, k + (raw ? 1 : 0), raw, pos); continue; }
            if (Character.isLetter(c) || c == '_') {
                int e = k; while (e < n && (Character.isLetterOrDigit(s.charAt(e)) || s.charAt(e) == '_')) e++;
                toks.add(new Tok("id", s.substring(k, e), pos)); col += e - k; k = e; continue;
            }
            if (Character.isDigit(c)) {
                int e = k; while (e < n && Character.isDigit(s.charAt(e))) e++;
                if (e < n && s.charAt(e) == 'L' && !(e + 1 < n && (Character.isLetterOrDigit(s.charAt(e + 1)) || s.charAt(e + 1) == '_'))) {
                    toks.add(new Tok("long", s.substring(k, e), pos));
                    col += e + 1 - k; k = e + 1; continue;
                }
                if (e < n && (Character.isLetter(s.charAt(e)) || s.charAt(e) == '_'))
                    throw new ParseError(Diag.at("U0901", pos, "this numeric literal is not supported yet", "`Int` and `Long` (`5L`) literals exist; `Float` comes later"));
                toks.add(new Tok("int", s.substring(k, e), pos));
                col += e - k; k = e; continue;
            }
            String two = k + 1 < n ? s.substring(k, k + 2) : "";
            if (List.of("->", "==", "!=", "<=", ">=", "+%", "-%", "*%", "&&", "||", "..", "=>", "??", ":=", "+=", "-=", "*=", "/=", "%=").contains(two)) { toks.add(new Tok("p", two, pos)); k += 2; col += 2; continue; }
            if ("(){}[]@:,.+-*/%<>=?!".indexOf(c) >= 0) { toks.add(new Tok("p", String.valueOf(c), pos)); k++; col++; continue; }
            throw new ParseError(Diag.at("U0101", pos, "unexpected character `" + c + "`"));
        }
        toks.add(new Tok("eof", "end of file", new Pos(line, col)));
    }

    /**
     * Lexes a string whose opening quote is at `k` (`raw` strings start one character earlier, at `r`). Handles `"..."`, `"""..."""`,
     * escapes, `{expr}` parts and, for a block, the indentation rule: the closing line's indentation is removed from every line, and the
     * first and last line breaks are not part of the string. Returns the index after the closing quote.
     */
    private int string(String s, int k, boolean raw, Pos pos) {
        int n = s.length();
        boolean block = s.startsWith("\"\"\"", k);
        int start = k + (block ? 3 : 1);
        int e = start, depth = 0;
        while (true) {
            if (e >= n) throw new ParseError(Diag.at("U0102", pos, "unterminated string"));
            char c = s.charAt(e);
            if (depth == 0) {
                if (block ? s.startsWith("\"\"\"", e) : c == '"') break;
                if (c == '\n' && !block) throw new ParseError(Diag.at("U0102", pos, "unterminated string", "use \"\"\" for a string over several lines"));
                if (!raw && c == '\\') { e += 2; continue; }
                if (!raw && c == '{') depth = 1;
            } else if (c == '{') depth++;
            else if (c == '}') depth--;
            else if (c == '"') e = skipInner(s, e, n);     // a string inside `{...}`: skip it whole
            e++;
        }
        String body = s.substring(start, e);
        int end = e + (block ? 3 : 1);
        int[] indent = {0};
        if (block) body = dedent(body, pos, indent);
        List<Object> parts = raw ? List.of(body) : pieces(body, pos, block, indent[0]);
        for (int q = k - (raw ? 1 : 0); q < end; q++) { if (s.charAt(q) == '\n') { line++; col = 1; } else col++; }
        toks.add(new Tok("str", body, pos, parts, line));
        return end;
    }

    /** At the opening quote of a string inside `{...}`: the index of its closing quote. `r"..."` has no escapes. */
    private static int skipInner(String s, int open, int n) {
        boolean raw = open > 0 && s.charAt(open - 1) == 'r' && (open < 2 || !(Character.isLetterOrDigit(s.charAt(open - 2)) || s.charAt(open - 2) == '_'));
        int e = open + 1;
        while (e < n && s.charAt(e) != '"' && s.charAt(e) != '\n') { if (!raw && s.charAt(e) == '\\') e++; e++; }
        return Math.min(e, n - 1);
    }

    /** The text block rule: drop the line break after the opening quotes and the one before the closing quotes, remove the closing line's indentation. */
    private String dedent(String body, Pos pos, int[] indentOut) {
        int nl = body.indexOf('\n');
        if (nl < 0 || !body.substring(0, nl).isBlank()) throw new ParseError(Diag.at("U0102", pos, "a `\"\"\"` string starts on the line after the quotes"));
        String rest = body.substring(nl + 1);
        int last = rest.lastIndexOf('\n');
        String closing = last < 0 ? rest : rest.substring(last + 1);
        if (!closing.isBlank()) throw new ParseError(Diag.at("U0102", pos, "the closing `\"\"\"` must be on its own line"));
        indentOut[0] = closing.length();
        String lines = last < 0 ? "" : rest.substring(0, last);
        StringBuilder out = new StringBuilder();
        String[] ls = lines.isEmpty() && last < 0 ? new String[0] : lines.split("\n", -1);
        for (int q = 0; q < ls.length; q++) {
            String l = ls[q];
            if (l.isBlank()) l = "";
            else if (l.startsWith(closing)) l = l.substring(closing.length());
            else throw new ParseError(Diag.at("U0102", new Pos(pos.line() + 1 + q, 1), "this line is indented less than the closing `\"\"\"`"));
            out.append(q > 0 ? "\n" : "").append(l);
        }
        return out.toString();
    }

    /** Splits string content into literal text (escapes resolved) and `{expr}` parts. */
    private List<Object> pieces(String body, Pos pos, boolean block, int indent) {
        List<Object> out = new ArrayList<>();
        StringBuilder lit = new StringBuilder();
        for (int q = 0; q < body.length(); q++) {
            char c = body.charAt(q);
            if (c == '\\' && q + 1 < body.length()) {
                char d = body.charAt(++q);
                switch (d) {
                    case 'n' -> lit.append('\n'); case 't' -> lit.append('\t'); case 'r' -> lit.append('\r'); case '0' -> lit.append('\0');
                    case '"' -> lit.append('"'); case '\\' -> lit.append('\\'); case '{' -> lit.append('{'); case '}' -> lit.append('}');
                    default -> throw new ParseError(Diag.at("U0102", pos, "unknown escape `\\" + d + "`"));
                }
            } else if (c == '{') {
                int depth = 1, e = q + 1;
                while (e < body.length() && depth > 0) {
                    char d = body.charAt(e);
                    if (d == '{') depth++; else if (d == '}') depth--;
                    else if (d == '"') e = skipInner(body, e, body.length());
                    e++;
                }
                if (depth != 0) throw new ParseError(Diag.at("U0102", pos, "`{` in a string is never closed", "write `\\{` for a brace"));
                if (lit.length() > 0) { out.add(lit.toString()); lit.setLength(0); }
                // Where the expression starts in the ORIGINAL source: a block's lines lost `indent` characters and start on the line after the quotes.
                int lineStart = body.lastIndexOf('\n', q) + 1;
                int lineIdx = (int) body.substring(0, q).chars().filter(x -> x == '\n').count();
                int srcLine = block ? pos.line() + 1 + lineIdx : pos.line();
                int srcCol = (q + 1 - lineStart) + 1 + (block ? indent : pos.col());
                out.add(new Embedded(body.substring(q + 1, e - 1), srcLine, srcCol));
                q = e - 1;
            } else lit.append(c);
        }
        if (lit.length() > 0 || out.isEmpty()) out.add(lit.toString());
        return out;
    }

    /** The words of the reserved list of ADR 0022 (and the literals), which never start a typed binding. */
    private static final Set<String> RESERVED = Set.of("class", "record", "enum", "interface", "var", "public", "private", "open", "override", "if", "else",
            "when", "for", "while", "in", "break", "continue", "return", "true", "false", "none", "self", "null", "super", "package", "import", "spawn", "init");

    /** A construct of the grammar before ADR 0022: one clear error that writes the new form. */
    private static ParseError old(Pos at, String what, String help) {
        return new ParseError(Diag.at("U0103", at, what + " is not part of the syntax any more (ADR 0022)", help));
    }

    /** Does token `k` start exactly where token `k - 1` ends, on the same line (no space between them)? */
    private boolean adjacent(int k) {
        Tok a = toks.get(k - 1), b = toks.get(k);
        return a.endLine == b.pos.line() && !a.kind.equals("str") && a.pos.line() == a.endLine && a.pos.col() + a.text.length() == b.pos.col();
    }

    private int lambdaBan;           // above 0 while the subject of a `when` is read: `{ _ -> ...` is its first arm, not a lambda

    private Tok peek() { return toks.get(i); }
    private boolean is(String text) { Tok t = peek(); return !t.kind.equals("str") && !t.kind.equals("eof") && t.text.equals(text); }
    private boolean accept(String text) { if (is(text)) { i++; return true; } return false; }
    private Tok expect(String text) {
        if (!is(text)) throw new ParseError(Diag.at("U0101", peek().pos, "expected `" + text + "`, found `" + peek().text + "`"));
        return toks.get(i++);
    }
    private Tok ident() {
        Tok t = peek();
        if (!t.kind.equals("id")) throw new ParseError(Diag.at("U0101", t.pos, "expected a name, found `" + t.text + "`"));
        i++; return t;
    }
    private String qname() { StringBuilder b = new StringBuilder(ident().text); while (accept(".")) b.append('.').append(ident().text); return b.toString(); }

    private final Map<Object, List<Annot>> annots = new IdentityHashMap<>();

    private <T> T noted(T decl, List<Annot> as) { if (!as.isEmpty()) annots.put(decl, as); return decl; }

    /** Zero or more `@Name(args)` in front of a declaration. */
    private List<Annot> annots() {
        List<Annot> out = new ArrayList<>();
        while (is("@")) {
            Pos p = toks.get(i++).pos;
            String name = qname();
            List<AnnotArg> args = new ArrayList<>();
            if (accept("(")) {
                while (!is(")")) {
                    Pos ap = peek().pos;
                    String an = null;
                    if (peek().kind.equals("id") && toks.get(i + 1).text.equals("=") && toks.get(i + 1).kind.equals("p")) { an = toks.get(i).text; i += 2; }
                    args.add(new AnnotArg(ap, an, annotValue()));
                    if (!accept(",")) break;
                }
                expect(")");
            }
            out.add(new Annot(p, name, args));
        }
        return out;
    }

    private AnnotValue annotValue() { return annotValue(false); }

    private static long annotInt(Tok n, boolean negative) {
        try { return negative ? -Long.parseLong(n.text) : Long.parseLong(n.text); }
        catch (NumberFormatException e) { throw new ParseError(Diag.at("U0238", n.pos, "this number is too large for an annotation value")); }
    }

    private AnnotValue annotValue(boolean inArray) {
        Tok t = peek();
        if (accept("-")) {
            Tok n = peek();
            if (!n.kind.equals("int")) throw new ParseError(Diag.at("U0238", n.pos, "an annotation value is a constant: `-` goes before a number"));
            i++;
            return new AVInt(t.pos, annotInt(n, true));
        }
        if (t.kind.equals("int")) { i++; return new AVInt(t.pos, annotInt(t, false)); }
        if (t.kind.equals("str")) {
            StringBuilder b = new StringBuilder();
            for (Object part : t.parts) {
                if (!(part instanceof String s)) throw new ParseError(Diag.at("U0238", t.pos, "an annotation value is a constant: a string with `{...}` is not one", "write the text without interpolation"));
                b.append(s);
            }
            i++;
            return new AVStr(t.pos, b.toString());
        }
        if (is("[")) {
            if (inArray) throw new ParseError(Diag.at("U0238", t.pos, "an annotation array does not contain arrays"));
            i++;
            List<AnnotValue> items = new ArrayList<>();
            while (!is("]")) { items.add(annotValue(true)); if (!accept(",")) break; }
            expect("]");
            return new AVArray(t.pos, items);
        }
        if (t.kind.equals("id")) {
            if (t.text.equals("true") || t.text.equals("false")) { i++; return new AVBool(t.pos, t.text.equals("true")); }
            return new AVName(t.pos, qname());
        }
        throw new ParseError(Diag.at("U0238", t.pos, "an annotation value is a constant (a number, a string, `true`/`false`, an enum constant or a `[...]` of them), found `" + t.text + "`"));
    }

    private Param param() {
        List<Annot> as = annots();
        Tok pn = ident();
        return noted(new Param(pn.pos, pn.text, typeOf(pn)), as);
    }

    /**
     * The type that follows a declared name: `id Long`, with no `:` (ADR 0013). The `:` of earlier versions is an error that says how
     * to write it, so old code gets one clear message instead of "expected a name".
     */
    private TypeRef typeOf(Tok name) {
        if (is(":")) throw new ParseError(Diag.at("U0101", peek().pos, "a type follows the name directly, without `:`", "write `" + name.text + " " + typeHint() + "`"));
        if (!startsType() || peek().pos.line() != lastLine()) throw new ParseError(Diag.at("U0101", peek().pos, "expected the type of `" + name.text + "`, found `" + peek().text + "`", "write `" + name.text + " Int`, with the type after the name"));
        return type();
    }

    /** The text of the type after a stray `:`, for the help line. */
    private String typeHint() {
        StringBuilder b = new StringBuilder();
        int depth = 0;                               // inside `[...]` a comma belongs to the type: `MutMap[String, Int]`
        for (int k = i + 1; k < toks.size() && toks.get(k).pos.line() == peek().pos.line(); k++) {
            String t = toks.get(k).text;
            if (toks.get(k).kind.equals("eof") || t.equals("}") || depth == 0 && (t.equals(",") || t.equals(")") || t.equals("=") || t.equals("{"))) break;
            if (t.equals("[")) depth++;
            if (t.equals("]")) depth--;
            b.append(t);
            if (t.equals(",")) b.append(' ');
        }
        return b.isEmpty() ? "Type" : b.toString();
    }

    /** Can a type start here? A name, `?T`, `[T]`, or `!T` (which `type()` reports as not supported yet). */
    private boolean startsType() { return peek().kind.equals("id") || is("?") || is("[") || is("!"); }

    private File file() {
        expect("package");
        String pkg = qname();
        List<Import> imports = new ArrayList<>();
        while (is("import")) { Pos p = peek().pos; i++; imports.add(new Import(p, qname())); }
        List<Fn> fns = new ArrayList<>();
        List<RecordDecl> records = new ArrayList<>();
        List<EnumDecl> enums = new ArrayList<>();
        List<ClassDecl> classes = new ArrayList<>();
        while (!peek().kind.equals("eof")) {
            Pos ap = peek().pos;
            List<Annot> as = annots();
            if (is("pub")) throw old(peek().pos, "`pub`", "write `public`");
            if (is("fn")) throw old(peek().pos, "`fn`", "write the function without a keyword: `name(a Int) -> Int { ... }`");
            if ((is("public") || is("private")) && List.of("record", "enum", "class", "interface", "open").contains(toks.get(i + 1).text)) {
                // `public` on a type is accepted: every type is public in the class file, and what is module-internal is the compiler's rule (ADR 0004)
                if (is("private")) throw new ParseError(Diag.at("U0901", peek().pos, "a `private` type is not supported yet", "types are module-internal or `public`"));
                i++;
            }
            if (is("record")) records.add(noted(record(), as));
            else if (is("enum")) { if (!as.isEmpty()) throw new ParseError(Diag.at("U0901", ap, "an annotation on an enum is not supported yet")); enums.add(enumDecl()); }
            else if (is("class") || is("interface") || is("open") && toks.get(i + 1).text.equals("class")) classes.add(noted(classDecl(), as));
            else fns.add(noted(fn(), as));
        }
        return new File(pkg, imports, fns, records, enums, classes, annots);
    }

    private ClassDecl classDecl() {
        boolean iface = is("interface");
        boolean open = !iface && accept("open");
        Tok kw = iface ? expect("interface") : expect("class");
        Tok name = ident();
        String superName = null; Pos superPos = null; List<Expr> superArgs = null;
        List<Ref> ifaces = new ArrayList<>();
        List<CtorParam> cps = null;                                  // the primary constructor: `class A(name String, var energy Int = 100)`
        if (!iface && is("(") && peek().pos.line() == lastLine()) {
            i++;
            cps = new ArrayList<>();
            while (!is(")")) { cps.add(ctorParam()); if (!accept(",")) break; }
            expect(")");
            boolean seenDefault = false;
            for (CtorParam c : cps) {
                if (c.def() != null) seenDefault = true;
                else if (seenDefault) throw new ParseError(Diag.at("U0101", c.pos(), "`" + c.name() + "` follows a parameter with a default and has none", "the parameters with a default come last"));
            }
        }
        if (accept(":")) {
            if (iface) throw new ParseError(Diag.at("U0901", peek().pos, "an interface extending interfaces is not supported yet"));
            Tok s = dottedIdent(); superName = s.text; superPos = s.pos;
            if (is("(") && peek().pos.line() == lastLine()) { i++; superArgs = args(); }          // `: Animal(name, 100)`: the superclass and the arguments of its constructor
            while (accept(",")) { Tok n = dottedIdent(); ifaces.add(new Ref(n.pos, n.text)); }
        }
        List<FieldDecl> fields = new ArrayList<>();
        List<InitDecl> inits = new ArrayList<>();
        List<MethodDecl> methods = new ArrayList<>();
        boolean hasBody = is("{");
        if (hasBody || iface) expect("{");
        while (hasBody && !is("}")) {
            if (peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", peek().pos, "expected `}` before the end of the file"));
            List<Annot> as = annots();
            Pos p = peek().pos;
            String vis = ""; boolean override = false, openMember = false;
            while (is("pub") || is("public") || is("private") || is("override") || is("open")) {
                String m = toks.get(i).text;
                if (m.equals("pub")) throw old(peek().pos, "`pub`", "write `public`");
                Pos mp = peek().pos;
                i++;
                if (is(":") && !m.equals("override")) throw new ParseError(Diag.at("U0105", mp, "a visibility section (`" + m + ":`) is not part of the syntax", "write `" + m + "` on each declaration (ADR 0022)"));
                if (m.equals("override")) override = true; else if (m.equals("open")) openMember = true; else vis = m.equals("public") ? "pub" : m;
            }
            if (is("fn")) throw old(peek().pos, "`fn`", "write the method without a keyword: `name(a Int) -> Int { ... }`");
            if (is("let")) throw old(peek().pos, "`let`", "write the field as `name Type` (or `var name Type`)");
            boolean method = peek().kind.equals("id") && toks.get(i + 1).text.equals("(") && (!is("init") || override) && !is("var");      // `override init()` is a Java method named init
            if (openMember && !method) throw new ParseError(Diag.at("U0105", p, "`open` goes on a method that a subclass may override", "remove `open` here"));
            if (iface && openMember) throw new ParseError(Diag.at("U0105", p, "the methods of an interface are open already", "remove `open`"));
            if (iface && !method) throw new ParseError(Diag.at("U0901", peek().pos, "an interface has only methods (`name(...) -> T`): fields and `init` are not supported in interfaces"));
            if (iface && !vis.isEmpty() || iface && override) throw new ParseError(Diag.at("U0901", p, "an interface method is public and has no modifier"));
            if (is("var") || !method && !is("init") && peek().kind.equals("id") && !RESERVED.contains(peek().text)) {
                boolean mutable = accept("var");
                Tok fname = ident();
                TypeRef t = typeOf(fname);
                fields.add(noted(new FieldDecl(p, vis.equals("pub"), mutable, fname.text, t, accept("=") ? expr() : null), as));
            } else if (is("init") && !override) {
                i++;
                expect("(");
                List<Param> ps = new ArrayList<>();
                while (!is(")")) { ps.add(param()); if (!accept(",")) break; }
                expect(")");
                inits.add(noted(new InitDecl(p, ps, block()), as));
            } else if (method) {
                Tok mname = ident();
                expect("(");
                List<Param> ps = new ArrayList<>();
                while (!is(")")) { ps.add(param()); if (!accept(",")) break; }
                expect(")");
                TypeRef ret = accept("->") ? type() : null;
                if (iface && (is("{") || is("="))) throw new ParseError(Diag.at("U0901", peek().pos, "a method with a body in an interface (a default method) is not supported yet"));
                methods.add(noted(new MethodDecl(p, vis, override, openMember, mname.text, ps, ret, iface ? null : body(ret, mname.pos)), as));
            } else throw new ParseError(Diag.at("U0101", peek().pos, "expected a field (`name Type` or `var name Type`), `init` or a method in a class, found `" + peek().text + "`"));
        }
        if (hasBody) expect("}");
        if (cps != null || superArgs != null) {
            if (!inits.isEmpty()) throw new ParseError(Diag.at("U0101", inits.get(0).pos(), "a class with a primary constructor has no `init`", "put the parameters in the class header: `class " + name.text + "(a Int)`"));
            primaryConstructor(kw.pos, cps == null ? List.of() : cps, superArgs, fields, inits);
        }
        return new ClassDecl(kw.pos, name.text, open, superName, superPos, fields, inits, methods, iface, ifaces);
    }

    /** A parameter of the primary constructor: `[public] [var] name Type [= default]`; it is a field, private unless `public`. */
    private record CtorParam(Pos pos, boolean pub, boolean var, String name, TypeRef type, Expr def) {}

    private CtorParam ctorParam() {
        boolean pub = false, var = false;
        Pos p = peek().pos;
        while (is("pub") || is("public") || is("private") || is("var")) {
            String m = toks.get(i++).text;
            if (m.equals("pub")) throw old(toks.get(i - 1).pos, "`pub`", "write `public`");
            if (m.equals("public")) pub = true; else if (m.equals("var")) var = true;
        }
        Tok n = ident();
        TypeRef t = typeOf(n);
        return new CtorParam(n.pos, pub, var, n.text, t, accept("=") ? expr() : null);
    }

    /**
     * The primary constructor is read as what the checker already knows: each parameter is a field (before the fields of the body), and `init` declarations
     * assign them, after the `super(...)` call of the header. A parameter with a default adds one `init` for each shorter list of arguments (ADR 0022).
     */
    private void primaryConstructor(Pos at, List<CtorParam> cps, List<Expr> superArgs, List<FieldDecl> fields, List<InitDecl> inits) {
        List<FieldDecl> own = new ArrayList<>();
        for (CtorParam c : cps) own.add(new FieldDecl(c.pos(), c.pub(), c.var(), c.name(), c.type(), null));
        fields.addAll(0, own);
        int first = cps.size();
        while (first > 0 && cps.get(first - 1).def() != null) first--;
        for (int k = cps.size(); k >= first; k--) {
            List<Param> ps = new ArrayList<>();
            List<Stmt> body = new ArrayList<>();
            if (superArgs != null) body.add(new SuperCall(at, superArgs));
            for (int q = 0; q < cps.size(); q++) {
                CtorParam c = cps.get(q);
                if (q < k) ps.add(new Param(c.pos(), c.name(), c.type()));
                body.add(new AssignMember(c.pos(), new Name(c.pos(), "this"), c.name(), q < k ? new Name(c.pos(), c.name()) : c.def()));
            }
            inits.add(new InitDecl(at, ps, body));
        }
    }

    private EnumDecl enumDecl() {
        Tok kw = expect("enum");
        Tok name = ident();
        expect("{");
        List<Variant> vs = new ArrayList<>();
        while (!is("}")) {
            if (peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", peek().pos, "expected `}` before the end of the file"));
            Tok vn = ident();
            List<Param> comps = new ArrayList<>();
            if (is("(") && peek().pos.line() == vn.pos.line()) {
                i++;
                while (!is(")")) {
                    Tok pn = ident();
                    comps.add(new Param(pn.pos, pn.text, typeOf(pn)));
                    if (!accept(",")) break;
                }
                expect(")");
            }
            vs.add(new Variant(vn.pos, vn.text, comps));
            accept(",");                                          // a newline or a comma separates variants (ADR 0022)
        }
        expect("}");
        return new EnumDecl(kw.pos, name.text, vs);
    }

    /** `if c { a } else { b }` as a value: each branch is one expression in braces, and `else` is required. */
    private Expr ifExpr() {
        Tok kw = expect("if");
        Expr c = expr();
        expect("{");
        Expr then = expr();
        expect("}");
        if (!is("else")) throw new ParseError(Diag.at("U0101", peek().pos, "an `if` that gives a value needs an `else`", "write `if c { a } else { b }`"));
        i++;
        Expr otherwise;
        if (is("if")) otherwise = ifExpr();
        else { expect("{"); otherwise = expr(); expect("}"); }
        return new IfExpr(kw.pos, c, then, otherwise);
    }

    /** `when subject { Pattern -> expr ... }` over an enum value, a `Result` or a `?T`; `when { condition -> expr ... _ -> expr }` is a chain of conditions (ADR 0022). */
    private Expr when() {
        Tok kw = expect("when");
        if (is("{")) return whenConditions(kw);
        lambdaBan++;
        Expr scrutinee;
        try { scrutinee = expr(); } finally { lambdaBan--; }
        expect("{");
        if (peek().kind.equals("int") || peek().kind.equals("long") || peek().kind.equals("str") || is("true") || is("false") || is("-")) return whenValues(kw, scrutinee);
        List<Arm> arms = new ArrayList<>();
        while (!is("}")) {
            if (peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", peek().pos, "expected `}` before the end of the file"));
            Pos p = peek().pos;
            Tok first = ident();
            Pattern pat;
            if (first.text.equals("_") && !is(".")) pat = new Pattern(first.pos, null, null, null, null);
            else if (first.text.equals("none") && is("->")) pat = new Pattern(first.pos, null, "none", null, null);          // `none`: the `?T` is null
            else if ((first.text.equals("Ok") || first.text.equals("Err")) && (is("(") || is("->")) && !is(".")) {                // the prelude: `Ok(v)`, `Err(e)`, `Ok` for a `Unit`
                List<String> binders = null; List<Pos> bpos = null;
                if (is("(") && peek().pos.line() == first.pos.line()) {
                    i++;
                    binders = new ArrayList<>(); bpos = new ArrayList<>();
                    while (!is(")")) { Tok b = ident(); binders.add(b.text); bpos.add(b.pos); if (!accept(",")) break; }
                    expect(")");
                }
                pat = new Pattern(first.pos, "Result", first.text, binders, bpos);
            }
            else if (first.text.equals("some") && is("(")) {                                                                 // `some(x)`: it is not
                i++;
                Tok b = ident();
                expect(")");
                pat = new Pattern(first.pos, null, "some", List.of(b.text), List.of(b.pos));
            } else {
                expect(".");
                Tok variant = ident();
                List<String> binders = null; List<Pos> bpos = null;
                if (is("(") && peek().pos.line() == variant.pos.line()) {
                    i++;
                    binders = new ArrayList<>(); bpos = new ArrayList<>();
                    while (!is(")")) { Tok b = ident(); binders.add(b.text); bpos.add(b.pos); if (!accept(",")) break; }
                    expect(")");
                }
                pat = new Pattern(first.pos, first.text, variant.text, binders, bpos);
            }
            arrow();
            arms.add(new Arm(p, pat, expr()));
        }
        expect("}");
        return new Match(kw.pos, scrutinee, arms);
    }

    /** A subject that can be read again for every arm: a name, a field of a name, or a literal. */
    private static boolean simpleSubject(Expr e) {
        return e instanceof Name || e instanceof IntLit || e instanceof LongLit || e instanceof StrLit || e instanceof BoolLit
                || e instanceof Member m && simpleSubject(m.recv());
    }

    /** `when x { 200 -> a  "no" -> b  _ -> c }`: arms are literals (`Int`, `Long`, `String`, `Bool`); read as `if x == 200 { a } else ...`. The subject is a name, so it is read once per arm without a side effect. */
    private Expr whenValues(Tok kw, Expr subject) {
        if (!simpleSubject(subject)) throw new ParseError(Diag.at("U0901", subject.pos(), "a `when` on numbers or strings takes a name as its subject", "bind it first: `value := ...`, then `when value { ... }`"));
        List<Expr> conds = new ArrayList<>(), vals = new ArrayList<>();
        Expr rest = null;
        while (!is("}")) {
            if (peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", peek().pos, "expected `}` before the end of the file"));
            Pos p = peek().pos;
            boolean wildcard = is("_") && toks.get(i + 1).text.equals("->");
            Expr lit = null;
            if (wildcard) i++;
            else {
                lit = unary();
                if (!(lit instanceof IntLit || lit instanceof LongLit || lit instanceof StrLit || lit instanceof BoolLit))
                    throw new ParseError(Diag.at("U0101", p, "a pattern of this `when` is a literal or `_`"));
            }
            arrow();
            Expr v = expr();
            if (rest != null) throw new ParseError(Diag.at("U0211", p, "unreachable arm: an earlier `_` covers everything"));
            if (wildcard) rest = v; else { conds.add(new Bin(p, "==", subject, lit)); vals.add(v); }
        }
        expect("}");
        if (rest == null) throw new ParseError(Diag.at("U0212", kw.pos, "a `when` on numbers or strings needs a `_` arm", "add `_ -> value` as the last arm"));
        Expr out = rest;
        for (int k = conds.size() - 1; k >= 0; k--) out = new IfExpr(conds.get(k).pos(), conds.get(k), vals.get(k), out);
        return out;
    }

    /** The `->` of a `when` arm; the `=>` of the old `match` is one clear error. */
    private void arrow() {
        if (is("=>")) throw old(peek().pos, "`=>`", "an arm is written `pattern -> value`");
        expect("->");
    }

    /** `when { c1 -> v1  c2 -> v2  _ -> v3 }`: the first true condition gives its value; `_` is required, last. Read as nested `if` expressions. */
    private Expr whenConditions(Tok kw) {
        expect("{");
        List<Expr> conds = new ArrayList<>(), vals = new ArrayList<>();
        Expr rest = null;
        while (!is("}")) {
            if (peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", peek().pos, "expected `}` before the end of the file"));
            Pos p = peek().pos;
            boolean wildcard = is("_") && toks.get(i + 1).text.equals("->");
            Expr c = wildcard ? null : expr();
            if (wildcard) i++;
            arrow();
            Expr v = expr();
            if (rest != null) throw new ParseError(Diag.at("U0211", p, "unreachable arm: an earlier `_` covers everything"));
            if (wildcard) rest = v; else { conds.add(c); vals.add(v); }
        }
        expect("}");
        if (rest == null) throw new ParseError(Diag.at("U0212", kw.pos, "a `when` without a subject needs a `_` arm", "add `_ -> value` as the last arm"));
        Expr out = rest;
        for (int k = conds.size() - 1; k >= 0; k--) out = new IfExpr(conds.get(k).pos(), conds.get(k), vals.get(k), out);
        return out;
    }

    private RecordDecl record() {
        Tok kw = expect("record");
        Tok name = ident();
        expect("(");
        List<Param> comps = new ArrayList<>();
        while (!is(")")) {
            comps.add(param());
            if (!accept(",")) break;
        }
        expect(")");
        return new RecordDecl(kw.pos, name.text, comps);
    }

    private Fn fn() {
        String vis = "";
        if (is("public") || is("private")) vis = toks.get(i++).text.equals("public") ? "pub" : "private";
        if (is("fn")) throw old(peek().pos, "`fn`", "write the function without a keyword: `name(a Int) -> Int { ... }`");
        Tok name = ident();
        expect("(");
        List<Param> ps = new ArrayList<>();
        while (!is(")")) {
            ps.add(param());
            if (!accept(",")) break;
        }
        expect(")");
        TypeRef ret = accept("->") ? type() : null;
        return new Fn(name.pos, vis, name.text, ps, ret, body(ret, name.pos));
    }

    /** `{ ... }`, or `= expr`: with a `->` the expression is the returned value, without one the function returns `Unit` and the expression must be a `Unit` (ADR 0022). */
    private List<Stmt> body(TypeRef ret, Pos at) {
        if (!is("=")) return block();
        Tok eq = toks.get(i++);
        if (peek().pos.line() != eq.pos.line()) throw new ParseError(Diag.at("U0101", peek().pos, "the expression of `=` starts on the same line", "write `name() -> T = expr`"));
        Expr e = expr();
        return List.of(ret != null ? new Return(e.pos(), e) : new UnitBody(e.pos(), e));
    }

    /** A name that may be dotted (`Callbacks.Handler`, a nested Java class): the parts must follow each other on one line. */
    private Tok dottedIdent() {
        Tok first = ident();
        StringBuilder sb = new StringBuilder(first.text);
        while (is(".") && i + 1 < toks.size() && toks.get(i + 1).kind.equals("id") && peek().pos.line() == lastLine()) { i++; sb.append('.').append(ident().text); }
        return sb.length() == first.text.length() ? first : new Tok(first.kind, sb.toString(), first.pos, first.parts, first.endLine);
    }

    private TypeRef type() {
        Pos p = peek().pos;
        if (accept("!")) {                                                 // `!T` is `Result[T, Throwable]`
            TypeRef ok = type();
            return new TypeRef(p, "Result", false, List.of(ok, new TypeRef(p, "java.lang.Throwable", false)));
        }
        boolean nullable = accept("?");
        if (accept("[")) {
            TypeRef elem = type();
            expect("]");
            return new TypeRef(p, "[]", nullable, List.of(elem));
        }
        Tok name = dottedIdent();
        if (is("[") && peek().pos.line() == lastLine()) {                  // `MutMap[K, V]`
            i++;
            List<TypeRef> targs = new ArrayList<>();
            do { targs.add(type()); } while (accept(","));
            expect("]");
            return new TypeRef(p, name.text, nullable, targs);
        }
        return new TypeRef(p, name.text, nullable);
    }

    private List<Stmt> block() {
        expect("{");
        List<Stmt> out = new ArrayList<>();
        while (!is("}")) {
            if (peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", peek().pos, "expected `}` before the end of the file"));
            out.add(stmt());
        }
        expect("}");
        return out;
    }

    private Stmt stmt() {
        Pos p = peek().pos;
        if (is("let")) throw old(p, "`let`", "write `name := value` (or `name Type = value`); `var name = value` for a variable");
        if (is("var")) {
            boolean mutable = toks.get(i++).text.equals("var");
            Tok nameTok = ident();
            String name = nameTok.text;
            TypeRef t = is("=") || peek().pos.line() != lastLine() ? null : typeOf(nameTok);      // `let x = 1`, `var x Int = 1`, `var x Int`
            if (!is("=")) {
                if (t == null) throw new ParseError(Diag.at("U0101", peek().pos, "`var " + name + "` needs a type or a value", "write `var " + name + " Int` or `var " + name + " = 0`"));
                return new Let(p, name, t, null, true);
            }
            expect("=");
            return new Let(p, name, t, expr(), mutable);
        }
        if (peek().kind.equals("id") && !RESERVED.contains(peek().text) && toks.get(i + 1).kind.equals("p") && toks.get(i + 1).pos.line() == p.line()) {
            String next = toks.get(i + 1).text;
            if (next.equals(":=")) {                                                    // `x := value`
                Tok name = toks.get(i); i += 2;
                return new Let(p, name.text, null, expr(), false);
            }
            if (next.equals(":")) { Tok name = toks.get(i++); typeOf(name); }           // `x: Int = 1`: the old colon
            if (next.equals("=")) { Tok name = toks.get(i); i += 2; return new Assign(p, name.text, expr()); }
            if (List.of("+=", "-=", "*=", "/=", "%=").contains(next)) {                 // `x += v` is `x = x + v`
                Tok name = toks.get(i); Tok op = toks.get(i + 1); i += 2;
                return new Assign(p, name.text, new Bin(op.pos, next.substring(0, 1), new Name(name.pos, name.text), expr()));
            }
        }
        if (typedBindingAhead()) {                                                      // `x Int = value`
            Tok name = ident();
            TypeRef t = type();
            if (!is("=")) throw new ParseError(Diag.at("U0101", peek().pos, "expected `=`, found `" + peek().text + "`", "an immutable binding needs a value; use `var " + name.text + " " + t.name() + "` for a variable assigned later"));
            i++;
            return new Let(p, name.text, t, expr(), false);
        }
        if (peek().kind.equals("id") && !RESERVED.contains(peek().text) && toks.get(i + 1).text.equals("(") && toks.get(i + 1).pos.line() == p.line() && localFunctionAhead())
            throw new ParseError(Diag.at("U0104", p, "a function is declared at the top of a file or in a type, not inside a body", "move `" + peek().text + "` out of this body"));
        if (accept("while")) { Expr c = expr(); return new While(p, c, block()); }
        if (accept("for")) {
            String v = ident().text;
            expect("in");
            Expr from = expr();
            if (accept("..")) { Expr to = expr(); return new ForRange(p, v, from, to, block()); }
            return new ForIn(p, v, from, block());
        }
        if (is("super") && toks.get(i + 1).text.equals("(")) { i += 2; return new SuperCall(p, args()); }
        if (accept("break")) return new Break(p);
        if (accept("continue")) return new Continue(p);
        if (accept("if")) {
            Expr c = expr();
            List<Stmt> then = block(), els = List.of();
            if (accept("else")) els = is("if") ? List.of(stmt()) : block();
            return new If(p, c, then, els);
        }
        if (accept("return")) {
            // A value follows only on the same line as `return`.
            boolean value = !is("}") && peek().pos.line() == p.line();
            return new Return(p, value ? expr() : null);
        }
        Expr e = expr();
        if (is("=") && e instanceof Member m) { i++; return new AssignMember(p, m.recv(), m.name(), expr()); }
        if (e instanceof Member m && peek().kind.equals("p") && List.of("+=", "-=", "*=", "/=", "%=").contains(peek().text)) {
            Tok op = toks.get(i++);
            return new AssignMember(p, m.recv(), m.name(), new Bin(op.pos, op.text.substring(0, 1), new Member(m.pos(), m.recv(), m.name()), expr()));
        }
        return new Do(p, e);
    }

    /** At a statement that starts with a name: is it `name Type = ...`? A type after a name needs a space before a `?`, `[` or `!` (so `f()?`, `xs[i]` and `a != b` stay what they are). */
    private boolean typedBindingAhead() {
        Tok n = peek();
        if (!n.kind.equals("id") || RESERVED.contains(n.text)) return false;
        Tok t = toks.get(i + 1);
        if (t.pos.line() != n.pos.line()) return false;
        if (t.kind.equals("id")) return !RESERVED.contains(t.text);
        if (!t.kind.equals("p") || adjacent(i + 1)) return false;
        if (t.text.equals("?") || t.text.equals("!")) return adjacent(i + 2) && toks.get(i + 2).pos.line() == n.pos.line();
        return t.text.equals("[");
    }

    /** `name(...)` at the start of a statement followed by `->`, `=` or a block that is not a lambda: a function being declared. */
    private boolean localFunctionAhead() {
        int depth = 0, k = i + 1;
        for (; k < toks.size(); k++) {
            Tok t = toks.get(k);
            if (t.kind.equals("eof")) return false;
            if (t.kind.equals("p") && t.text.equals("(")) depth++;
            if (t.kind.equals("p") && t.text.equals(")") && --depth == 0) break;
        }
        if (k + 1 >= toks.size() || toks.get(k + 1).pos.line() != toks.get(k).endLine) return false;
        Tok after = toks.get(k + 1);
        if (!after.kind.equals("p")) return false;
        if (after.text.equals("->") || after.text.equals("=")) return true;
        if (!after.text.equals("{")) return false;
        int save = i; i = k + 1;
        boolean lambda = lambdaAhead();
        i = save;
        return !lambda;
    }

    private Expr expr() {
        Expr l = and();
        while (is("||")) { Tok op = toks.get(i++); l = new Bin(op.pos, "||", l, and()); }
        return l;
    }

    private Expr and() {
        Expr l = cmp();
        while (is("&&")) { Tok op = toks.get(i++); l = new Bin(op.pos, "&&", l, cmp()); }
        return l;
    }

    private Expr cmp() {
        Expr l = coalesce();
        for (String op : List.of("==", "!=", "<=", ">=", "<", ">")) {
            if (is(op)) { Pos p = peek().pos; i++; return new Bin(p, op, l, coalesce()); }
        }
        return l;
    }

    /** `a ?? b`: right associative, looser than `+`, tighter than the comparisons. */
    private Expr coalesce() {
        Expr l = add();
        if (is("??") && peek().pos.line() == lastLine()) { Tok op = toks.get(i++); return new Coalesce(op.pos, l, coalesce()); }
        return l;
    }

    private Expr add() {
        Expr l = mul();
        while ((is("+") || is("-") || is("+%") || is("-%")) && peek().pos.line() == lastLine()) {
            Tok op = toks.get(i++);
            l = new Bin(op.pos, op.text, l, mul());
        }
        return l;
    }

    private Expr mul() {
        Expr l = unary();
        while ((is("*") || is("/") || is("%") || is("*%")) && peek().pos.line() == lastLine()) {
            Tok op = toks.get(i++);
            l = new Bin(op.pos, op.text, l, unary());
        }
        return l;
    }

    private Expr unary() {
        if (is("-") || is("!")) {
            Tok op = toks.get(i++);
            if (op.text.equals("-") && peek().kind.equals("long")) {
                Tok n = toks.get(i++);
                return postfixRest(new LongLit(op.pos, new java.math.BigInteger(n.text).negate()));
            }
            if (op.text.equals("-") && is_int()) {            // `-2147483648`: the minus belongs to the literal
                Tok n = toks.get(i++);
                return postfixRest(new IntLit(op.pos, -parseInt(n)));
            }
            return new Unary(op.pos, op.text, unary());
        }
        return postfix();
    }

    private boolean is_int() { return peek().kind.equals("int"); }

    private static long parseInt(Tok t) {
        try { return Long.parseLong(t.text); }
        catch (NumberFormatException e) { throw new ParseError(Diag.at("U0102", t.pos, "integer literal `" + t.text + "` is too large")); }
    }

    private int lastLine() { return toks.get(i - 1).endLine; }       // a text block ends on a later line than it starts

    private Expr postfix() { return postfixRest(primary()); }

    /** Does a lambda start here: `{ -> ...` or `{ a, b -> ...`? Nothing else can follow `{` that way, so a block is never taken for one. */
    private boolean lambdaAhead() {
        if (!is("{")) return false;
        int k = i + 1;
        if (arrowAt(k)) return true;
        while (toks.get(k).kind.equals("id")) {
            k++;
            if (arrowAt(k)) return true;
            if (!(toks.get(k).kind.equals("p") && toks.get(k).text.equals(","))) return false;
            k++;
        }
        return false;
    }

    private boolean arrowAt(int k) { return toks.get(k).kind.equals("p") && toks.get(k).text.equals("->"); }

    private Lambda lambda() {
        Pos p = expect("{").pos;
        List<String> names = new ArrayList<>();
        List<Pos> poss = new ArrayList<>();
        while (!is("->")) { Tok n = ident(); names.add(n.text); poss.add(n.pos); if (!accept(",")) break; }
        expect("->");
        List<Stmt> body = new ArrayList<>();
        while (!is("}")) {
            if (peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", peek().pos, "expected `}` before the end of the file"));
            body.add(stmt());
        }
        expect("}");
        return new Lambda(p, names, poss, body);
    }

    /** A lambda written after a call's parentheses (or after a name) on the same line is its last argument: `run { -> work() }`. */
    private boolean trailingLambda() { return lambdaBan == 0 && lambdaAhead() && peek().pos.line() == lastLine(); }

    /** `Outer.Inner[String]()`: a Java class named with dots, given type arguments and called. Null (nothing consumed) when it is not that. */
    private Construct qualifiedConstruct(Expr qual, Tok n) {
        if (!is("[") || peek().pos.line() != lastLine() || !Character.isUpperCase(n.text.charAt(0))) return null;
        StringBuilder name = new StringBuilder();
        Expr q = qual;
        while (q instanceof Member m) { name.insert(0, "." + m.name()); q = m.recv(); }
        if (!(q instanceof Name nm)) return null;
        name.insert(0, nm.name()).append('.').append(n.text);
        int save = i;
        try {
            i++;
            List<TypeRef> found = new ArrayList<>();
            do { found.add(type()); } while (accept(","));
            expect("]");
            if (is("(") && peek().pos.line() == lastLine()) { i++; return new Construct(nm.pos(), name.toString(), found, args()); }
        } catch (ParseError e) { /* not a type list */ }
        i = save;
        return null;
    }

    private Expr postfixRest(Expr e) {
        while (true) {
            if (is(".") && peek().pos.line() == lastLine()) {
                i++;
                Tok n = ident();
                Construct qualified = qualifiedConstruct(e, n);
                if (qualified != null) e = qualified;
                else if (is("(") && peek().pos.line() == lastLine()) { i++; e = new Call(n.pos, e, n.text, args()); if (trailingLambda()) e = withLambda((Call) e); }
                else if (trailingLambda()) e = new Call(n.pos, e, n.text, List.of(lambda()));
                else e = new Member(n.pos, e, n.text);
            } else if (is("?") && peek().pos.line() == lastLine()) {                       // `e?`: `??` is its own token
                Tok q = toks.get(i++);
                e = new Propagate(q.pos, e);
            } else if (is("(") && e instanceof Name nm && peek().pos.line() == lastLine()) {
                i++;
                e = new Call(nm.pos(), null, nm.name(), args());
                if (trailingLambda()) e = withLambda((Call) e);
            } else if (e instanceof Name nm && trailingLambda()) {
                e = new Call(nm.pos(), null, nm.name(), List.of(lambda()));
            } else return e;
        }
    }

    private Call withLambda(Call c) {
        List<Expr> a = new ArrayList<>(c.args());
        a.add(lambda());
        return new Call(c.pos(), c.recv(), c.name(), a);
    }

    private List<Expr> args() {
        int saved = lambdaBan; lambdaBan = 0;
        List<Expr> a = new ArrayList<>();
        while (!is(")")) { a.add(expr()); if (!accept(",")) break; }
        expect(")");
        lambdaBan = saved;
        return a;
    }

    private Expr primary() {
        Tok t = peek();
        switch (t.kind) {
            case "int" -> { i++; return new IntLit(t.pos, parseInt(t)); }
            case "long" -> { i++; return new LongLit(t.pos, new java.math.BigInteger(t.text)); }
            case "str" -> {
                i++;
                if (t.parts.size() == 1 && t.parts.get(0) instanceof String only) return new StrLit(t.pos, only);
                List<Expr> parts = new ArrayList<>();
                for (Object o : t.parts) {
                    if (o instanceof String lit) parts.add(new StrLit(t.pos, lit));
                    else {
                        Embedded em = (Embedded) o;
                        Parser sub = new Parser(em.src(), em.line(), em.col());
                        if (sub.toks.size() == 1) throw new ParseError(Diag.at("U0101", new Pos(em.line(), em.col()), "an empty `{}` in a string"));
                        Expr e = sub.expr();
                        if (!sub.peek().kind.equals("eof")) throw new ParseError(Diag.at("U0101", sub.peek().pos, "unexpected `" + sub.peek().text + "` inside `{...}` of a string"));
                        parts.add(e);
                    }
                }
                return new Interp(t.pos, parts);
            }
            case "id" -> {
                if (t.text.equals("match")) throw old(t.pos, "`match`", "write `when subject { Pattern -> value }`");
                if (t.text.equals("when")) return when();
                if (t.text.equals("this")) throw old(t.pos, "`this`", "the receiver is `self`");
                if (t.text.equals("self")) { i++; return new Name(t.pos, "this"); }
                if (t.text.equals("if")) return ifExpr();
                i++;
                return switch (t.text) {
                    case "true" -> new BoolLit(t.pos, true);
                    case "false" -> new BoolLit(t.pos, false);
                    case "null", "none" -> new NullLit(t.pos);
                    case "some" -> {                                       // `some(x)` is `x`: a value is accepted where a `?T` is expected
                        if (!(is("(") && peek().pos.line() == lastLine())) yield new Name(t.pos, t.text);
                        i++;
                        List<Expr> a = args();
                        if (a.size() != 1) throw new ParseError(Diag.at("U0204", t.pos, "`some` takes 1 argument, not " + a.size()));
                        yield a.get(0);
                    }
                    default -> {
                        Expr built = null;
                        if (is("[") && peek().pos.line() == lastLine() && Character.isUpperCase(t.text.charAt(0))) {      // `MutList[String]()`: a type with arguments, called
                            int save = i;
                            List<TypeRef> targs = null;
                            try {
                                i++;
                                List<TypeRef> found = new ArrayList<>();
                                do { found.add(type()); } while (accept(","));
                                expect("]");
                                if (is("(") && peek().pos.line() == lastLine()) { i++; targs = found; }
                            } catch (ParseError e) { /* not a type list: it was a name */ }
                            if (targs == null) i = save;
                            else built = new Construct(t.pos, t.text, targs, args());          // from here on it is a construction: its errors are reported as they are
                        }
                        yield built != null ? built : new Name(t.pos, t.text);
                    }
                };
            }
            default -> {
                if (lambdaAhead()) return lambda();
                if (accept("(")) { int saved = lambdaBan; lambdaBan = 0; Expr e = expr(); expect(")"); lambdaBan = saved; return e; }
                if (accept("[")) {                                   // `[a, b, c]`
                    List<Expr> items = new ArrayList<>();
                    if (!is("]")) do { items.add(expr()); } while (accept(",") && !is("]"));
                    expect("]");
                    return new ListLit(t.pos, items);
                }
                throw new ParseError(Diag.at("U0101", t.pos, "expected an expression, found `" + t.text + "`"));
            }
        }
    }
}
