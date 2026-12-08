package uirac;

import java.util.*;
import uirac.Syntax.*;

/** Lexer and recursive-descent parser. Statements end at a newline or a `}`; the prototype reads them without separators. */
public final class Parser {
    private record Tok(String kind, String text, Pos pos) {}   // kind: id, int, str, p (punctuation), eof

    @SuppressWarnings("serial")
    public static final class ParseError extends RuntimeException {
        final transient Diag diag;
        ParseError(Diag d) { super(d.message()); diag = d; }
        public Diag diag() { return diag; }
    }

    private final List<Tok> toks = new ArrayList<>();
    private int i;

    public static File parse(String src) {
        Parser p = new Parser(src);
        return p.file();
    }

    private Parser(String s) {
        int line = 1, col = 1, n = s.length();
        for (int k = 0; k < n; ) {
            char c = s.charAt(k);
            Pos pos = new Pos(line, col);
            if (c == '\n') { line++; col = 1; k++; continue; }
            if (Character.isWhitespace(c)) { col++; k++; continue; }
            if (c == '/' && k + 1 < n && s.charAt(k + 1) == '/') { while (k < n && s.charAt(k) != '\n') k++; continue; }
            if (Character.isLetter(c) || c == '_') {
                int e = k; while (e < n && (Character.isLetterOrDigit(s.charAt(e)) || s.charAt(e) == '_')) e++;
                toks.add(new Tok("id", s.substring(k, e), pos)); col += e - k; k = e; continue;
            }
            if (Character.isDigit(c)) {
                int e = k; while (e < n && Character.isDigit(s.charAt(e))) e++;
                toks.add(new Tok("int", s.substring(k, e), pos)); col += e - k; k = e; continue;
            }
            if (c == '"') {
                StringBuilder b = new StringBuilder(); int e = k + 1;
                while (e < n && s.charAt(e) != '"' && s.charAt(e) != '\n') {
                    char d = s.charAt(e);
                    if (d == '\\' && e + 1 < n) { e++; d = switch (s.charAt(e)) { case 'n' -> '\n'; case 't' -> '\t'; case '"' -> '"'; case '\\' -> '\\';
                        default -> throw new ParseError(Diag.at("U0102", new Pos(line, col + e - k), "unknown escape `\\" + s.charAt(e) + "`")); }; }
                    b.append(d); e++;
                }
                if (e >= n || s.charAt(e) != '"') throw new ParseError(Diag.at("U0102", pos, "unterminated string"));
                toks.add(new Tok("str", b.toString(), pos)); col += e + 1 - k; k = e + 1; continue;
            }
            String two = k + 1 < n ? s.substring(k, k + 2) : "";
            if (List.of("->", "==", "!=", "<=", ">=").contains(two)) { toks.add(new Tok("p", two, pos)); k += 2; col += 2; continue; }
            if ("(){}:,.+-<>=?".indexOf(c) >= 0) { toks.add(new Tok("p", String.valueOf(c), pos)); k++; col++; continue; }
            throw new ParseError(Diag.at("U0101", pos, "unexpected character `" + c + "`"));
        }
        toks.add(new Tok("eof", "end of file", new Pos(line, col)));
    }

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

    private File file() {
        expect("package");
        String pkg = qname();
        List<Import> imports = new ArrayList<>();
        while (is("import")) { Pos p = peek().pos; i++; imports.add(new Import(p, qname())); }
        List<Fn> fns = new ArrayList<>();
        while (!peek().kind.equals("eof")) fns.add(fn());
        return new File(pkg, imports, fns);
    }

    private Fn fn() {
        String vis = is("pub") || is("private") ? toks.get(i++).text : "";
        Tok kw = expect("fn");
        Tok name = ident();
        expect("(");
        List<Param> ps = new ArrayList<>();
        while (!is(")")) {
            Tok pn = ident(); expect(":");
            ps.add(new Param(pn.pos, pn.text, type()));
            if (!accept(",")) break;
        }
        expect(")");
        TypeRef ret = accept("->") ? type() : null;
        return new Fn(kw.pos, vis, name.text, ps, ret, block());
    }

    private TypeRef type() {
        Pos p = peek().pos;
        boolean nullable = accept("?");
        return new TypeRef(p, ident().text, nullable);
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
        if (accept("let")) {
            String name = ident().text;
            TypeRef t = accept(":") ? type() : null;
            expect("=");
            return new Let(p, name, t, expr());
        }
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
        return new Do(p, expr());
    }

    private Expr expr() {
        Expr l = add();
        for (String op : List.of("==", "!=", "<=", ">=", "<", ">")) {
            if (is(op)) { Pos p = peek().pos; i++; return new Bin(p, op, l, add()); }
        }
        return l;
    }

    private Expr add() {
        Expr l = postfix();
        while ((is("+") || is("-")) && peek().pos.line() == lastLine()) {
            Tok op = toks.get(i++);
            l = new Bin(op.pos, op.text, l, postfix());
        }
        return l;
    }

    private int lastLine() { return toks.get(i - 1).pos.line(); }

    private Expr postfix() {
        Expr e = primary();
        while (true) {
            if (is(".") && peek().pos.line() == lastLine()) {
                i++;
                Tok n = ident();
                expect("(");
                e = new Call(n.pos, e, n.text, args());
            } else if (is("(") && e instanceof Name nm && peek().pos.line() == lastLine()) {
                i++;
                e = new Call(nm.pos(), null, nm.name(), args());
            } else return e;
        }
    }

    private List<Expr> args() {
        List<Expr> a = new ArrayList<>();
        while (!is(")")) { a.add(expr()); if (!accept(",")) break; }
        expect(")");
        return a;
    }

    private Expr primary() {
        Tok t = peek();
        switch (t.kind) {
            case "int" -> {
                i++;
                try { return new IntLit(t.pos, Long.parseLong(t.text)); }
                catch (NumberFormatException e) { throw new ParseError(Diag.at("U0102", t.pos, "integer literal `" + t.text + "` is too large")); }
            }
            case "str" -> { i++; return new StrLit(t.pos, t.text); }
            case "id" -> {
                i++;
                return switch (t.text) {
                    case "true" -> new BoolLit(t.pos, true);
                    case "false" -> new BoolLit(t.pos, false);
                    case "null" -> new NullLit(t.pos);
                    default -> new Name(t.pos, t.text);
                };
            }
            default -> {
                if (accept("(")) { Expr e = expr(); expect(")"); return e; }
                throw new ParseError(Diag.at("U0101", t.pos, "expected an expression, found `" + t.text + "`"));
            }
        }
    }
}
