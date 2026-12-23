package com.luacore.runtime.model;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zero-dependency Molang expression compiler & evaluator for Blockbench (.bbmodel) and Bedrock (.animation.json)
 * keyframe tracks. Uses Minecraft Bedrock / Blockbench degree-based trigonometry and query/math conventions.
 */
public final class MolangEngine {
    @FunctionalInterface
    public interface CompiledExpr {
        double eval(MolangContext ctx);
    }

    public static final class MolangContext {
        public double animTime;
        public double lifeTime;
        public double groundSpeed;
        public double modifiedDistanceMoved;
        public double modifiedMoveSpeed;
        public double animSpeed = 1.0;
        public double health = 20.0;
        public double maxHealth = 20.0;
        public double hurtTime;
        public double headXRot;
        public double headYRot;
        public boolean isMoving;
        public boolean isInWater;
        public boolean isOnGround = true;
        public boolean isSprinting;
        public boolean isSneaking;
        public boolean isRiding;
        public boolean isSitting;
        public boolean isSwimming;
        public boolean isAlive = true;
        public final Map<String, Double> variables = new HashMap<>();

        public double resolveQuery(String name) {
            return switch (name) {
                case "anim_time" -> animTime;
                case "life_time" -> lifeTime;
                case "ground_speed" -> groundSpeed;
                case "modified_distance_moved" -> modifiedDistanceMoved;
                case "modified_move_speed" -> modifiedMoveSpeed;
                case "anim_speed" -> animSpeed;
                case "health" -> health;
                case "max_health" -> maxHealth;
                case "hurt_time" -> hurtTime;
                case "head_x_rotation" -> headXRot;
                case "head_y_rotation" -> headYRot;
                case "is_moving" -> isMoving ? 1.0 : 0.0;
                case "is_in_water" -> isInWater ? 1.0 : 0.0;
                case "is_on_ground" -> isOnGround ? 1.0 : 0.0;
                case "is_sprinting" -> isSprinting ? 1.0 : 0.0;
                case "is_sneaking" -> isSneaking ? 1.0 : 0.0;
                case "is_riding" -> isRiding ? 1.0 : 0.0;
                case "is_sitting" -> isSitting ? 1.0 : 0.0;
                case "is_swimming" -> isSwimming ? 1.0 : 0.0;
                case "is_alive" -> isAlive ? 1.0 : 0.0;
                default -> variables.getOrDefault("q." + name, 0.0);
            };
        }

        public double getVar(String name) {
            return variables.getOrDefault(name, 0.0);
        }

        public void setVar(String name, double value) {
            variables.put(name, value);
        }
    }

    private static final Map<String, CompiledExpr> CACHE = new ConcurrentHashMap<>();
    private static final CompiledExpr ZERO = ctx -> 0.0;

    private MolangEngine() {}

    public static CompiledExpr compile(String raw) {
        if (raw == null) return ZERO;
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) return ZERO;

        // Fast path for plain numeric literals
        try {
            double val = Double.parseDouble(trimmed);
            return ctx -> val;
        } catch (NumberFormatException ignored) {
        }

        return CACHE.computeIfAbsent(trimmed, MolangEngine::parseSafely);
    }

    public static double eval(String expr, MolangContext ctx) {
        double v = compile(expr).eval(ctx);
        return Double.isFinite(v) ? v : 0.0;
    }

    private static CompiledExpr parseSafely(String source) {
        try {
            Parser parser = new Parser(tokenize(source));
            return parser.parseProgram();
        } catch (Exception e) {
            return ZERO;
        }
    }

    private enum TokType {
        NUM, IDENT,
        PLUS, MINUS, STAR, SLASH, PERCENT,
        LPAREN, RPAREN, COMMA, SEMI, QUESTION, COLON,
        EQ, EQEQ, NEQ, LT, LTE, GT, GTE, AND, OR, BANG,
        EOF
    }

    private record Tok(TokType type, String text) {}

    private static List<Tok> tokenize(String s) {
        List<Tok> out = new ArrayList<>();
        int i = 0, n = s.length();
        while (i < n) {
            char c = s.charAt(i);
            if (Character.isWhitespace(c)) {
                i++;
                continue;
            }
            if (Character.isDigit(c) || (c == '.' && i + 1 < n && Character.isDigit(s.charAt(i + 1)))) {
                int start = i;
                while (i < n && (Character.isDigit(s.charAt(i)) || s.charAt(i) == '.')) i++;
                if (i < n && (s.charAt(i) == 'e' || s.charAt(i) == 'E')) {
                    i++;
                    if (i < n && (s.charAt(i) == '+' || s.charAt(i) == '-')) i++;
                    while (i < n && Character.isDigit(s.charAt(i))) i++;
                }
                out.add(new Tok(TokType.NUM, s.substring(start, i)));
                continue;
            }
            if (Character.isLetter(c) || c == '_') {
                int start = i;
                while (i < n && (Character.isLetterOrDigit(s.charAt(i)) || s.charAt(i) == '_' || s.charAt(i) == '.')) {
                    i++;
                }
                out.add(new Tok(TokType.IDENT, s.substring(start, i).toLowerCase(Locale.ROOT)));
                continue;
            }
            char next = i + 1 < n ? s.charAt(i + 1) : '\0';
            switch (c) {
                case '+' -> { out.add(new Tok(TokType.PLUS, "+")); i++; }
                case '-' -> { out.add(new Tok(TokType.MINUS, "-")); i++; }
                case '*' -> { out.add(new Tok(TokType.STAR, "*")); i++; }
                case '/' -> { out.add(new Tok(TokType.SLASH, "/")); i++; }
                case '%' -> { out.add(new Tok(TokType.PERCENT, "%")); i++; }
                case '(' -> { out.add(new Tok(TokType.LPAREN, "(")); i++; }
                case ')' -> { out.add(new Tok(TokType.RPAREN, ")")); i++; }
                case ',' -> { out.add(new Tok(TokType.COMMA, ",")); i++; }
                case ';' -> { out.add(new Tok(TokType.SEMI, ";")); i++; }
                case '?' -> { out.add(new Tok(TokType.QUESTION, "?")); i++; }
                case ':' -> { out.add(new Tok(TokType.COLON, ":")); i++; }
                case '=' -> {
                    if (next == '=') { out.add(new Tok(TokType.EQEQ, "==")); i += 2; }
                    else { out.add(new Tok(TokType.EQ, "=")); i++; }
                }
                case '!' -> {
                    if (next == '=') { out.add(new Tok(TokType.NEQ, "!=")); i += 2; }
                    else { out.add(new Tok(TokType.BANG, "!")); i++; }
                }
                case '<' -> {
                    if (next == '=') { out.add(new Tok(TokType.LTE, "<=")); i += 2; }
                    else { out.add(new Tok(TokType.LT, "<")); i++; }
                }
                case '>' -> {
                    if (next == '=') { out.add(new Tok(TokType.GTE, ">=")); i += 2; }
                    else { out.add(new Tok(TokType.GT, ">")); i++; }
                }
                case '&' -> {
                    if (next == '&') { out.add(new Tok(TokType.AND, "&&")); i += 2; }
                    else i++;
                }
                case '|' -> {
                    if (next == '|') { out.add(new Tok(TokType.OR, "||")); i += 2; }
                    else i++;
                }
                default -> i++;
            }
        }
        out.add(new Tok(TokType.EOF, ""));
        return out;
    }

    private static final class Parser {
        private final List<Tok> tokens;
        private int pos = 0;

        Parser(List<Tok> tokens) {
            this.tokens = tokens;
        }

        private Tok peek() { return tokens.get(pos); }
        private Tok peekNext() { return pos + 1 < tokens.size() ? tokens.get(pos + 1) : tokens.get(tokens.size() - 1); }
        private Tok consume() { return tokens.get(pos++); }
        private boolean match(TokType t) {
            if (peek().type() == t) { pos++; return true; }
            return false;
        }

        CompiledExpr parseProgram() {
            List<CompiledExpr> stmts = new ArrayList<>();
            while (peek().type() != TokType.EOF) {
                if (match(TokType.SEMI)) continue;
                if (peek().type() == TokType.IDENT && "return".equals(peek().text())) {
                    consume();
                    stmts.add(parseTernary());
                    match(TokType.SEMI);
                    break;
                }
                if (peek().type() == TokType.IDENT && peekNext().type() == TokType.EQ) {
                    String varName = normalizeVarName(consume().text());
                    consume(); // '='
                    CompiledExpr rhs = parseTernary();
                    stmts.add(ctx -> {
                        double v = rhs.eval(ctx);
                        ctx.setVar(varName, v);
                        return v;
                    });
                } else {
                    stmts.add(parseTernary());
                }
                match(TokType.SEMI);
            }
            if (stmts.isEmpty()) return ZERO;
            if (stmts.size() == 1) return stmts.get(0);
            return ctx -> {
                double last = 0.0;
                for (CompiledExpr st : stmts) last = st.eval(ctx);
                return last;
            };
        }

        private CompiledExpr parseTernary() {
            CompiledExpr cond = parseOr();
            if (match(TokType.QUESTION)) {
                CompiledExpr tBranch = parseTernary();
                CompiledExpr fBranch = match(TokType.COLON) ? parseTernary() : ZERO;
                return ctx -> cond.eval(ctx) != 0.0 ? tBranch.eval(ctx) : fBranch.eval(ctx);
            }
            return cond;
        }

        private CompiledExpr parseOr() {
            CompiledExpr left = parseAnd();
            while (match(TokType.OR)) {
                CompiledExpr l = left;
                CompiledExpr r = parseAnd();
                left = ctx -> (l.eval(ctx) != 0.0 || r.eval(ctx) != 0.0) ? 1.0 : 0.0;
            }
            return left;
        }

        private CompiledExpr parseAnd() {
            CompiledExpr left = parseEquality();
            while (match(TokType.AND)) {
                CompiledExpr l = left;
                CompiledExpr r = parseEquality();
                left = ctx -> (l.eval(ctx) != 0.0 && r.eval(ctx) != 0.0) ? 1.0 : 0.0;
            }
            return left;
        }

        private CompiledExpr parseEquality() {
            CompiledExpr left = parseComparison();
            while (peek().type() == TokType.EQEQ || peek().type() == TokType.NEQ) {
                TokType op = consume().type();
                CompiledExpr l = left;
                CompiledExpr r = parseComparison();
                left = op == TokType.EQEQ
                        ? ctx -> Math.abs(l.eval(ctx) - r.eval(ctx)) < 1e-9 ? 1.0 : 0.0
                        : ctx -> Math.abs(l.eval(ctx) - r.eval(ctx)) >= 1e-9 ? 1.0 : 0.0;
            }
            return left;
        }

        private CompiledExpr parseComparison() {
            CompiledExpr left = parseAddSub();
            while (peek().type() == TokType.LT || peek().type() == TokType.LTE
                    || peek().type() == TokType.GT || peek().type() == TokType.GTE) {
                TokType op = consume().type();
                CompiledExpr l = left;
                CompiledExpr r = parseAddSub();
                left = switch (op) {
                    case LT -> ctx -> l.eval(ctx) < r.eval(ctx) ? 1.0 : 0.0;
                    case LTE -> ctx -> l.eval(ctx) <= r.eval(ctx) ? 1.0 : 0.0;
                    case GT -> ctx -> l.eval(ctx) > r.eval(ctx) ? 1.0 : 0.0;
                    default -> ctx -> l.eval(ctx) >= r.eval(ctx) ? 1.0 : 0.0;
                };
            }
            return left;
        }

        private CompiledExpr parseAddSub() {
            CompiledExpr left = parseMulDiv();
            while (peek().type() == TokType.PLUS || peek().type() == TokType.MINUS) {
                TokType op = consume().type();
                CompiledExpr l = left;
                CompiledExpr r = parseMulDiv();
                left = op == TokType.PLUS
                        ? ctx -> l.eval(ctx) + r.eval(ctx)
                        : ctx -> l.eval(ctx) - r.eval(ctx);
            }
            return left;
        }

        private CompiledExpr parseMulDiv() {
            CompiledExpr left = parseUnary();
            while (peek().type() == TokType.STAR || peek().type() == TokType.SLASH || peek().type() == TokType.PERCENT) {
                TokType op = consume().type();
                CompiledExpr l = left;
                CompiledExpr r = parseUnary();
                left = switch (op) {
                    case STAR -> ctx -> l.eval(ctx) * r.eval(ctx);
                    case SLASH -> ctx -> {
                        double d = r.eval(ctx);
                        return d == 0.0 ? 0.0 : l.eval(ctx) / d;
                    };
                    default -> ctx -> {
                        double d = r.eval(ctx);
                        return d == 0.0 ? 0.0 : l.eval(ctx) % d;
                    };
                };
            }
            return left;
        }

        private CompiledExpr parseUnary() {
            if (match(TokType.MINUS)) {
                CompiledExpr inner = parseUnary();
                return ctx -> -inner.eval(ctx);
            }
            if (match(TokType.PLUS)) {
                return parseUnary();
            }
            if (match(TokType.BANG)) {
                CompiledExpr inner = parseUnary();
                return ctx -> inner.eval(ctx) == 0.0 ? 1.0 : 0.0;
            }
            return parsePrimary();
        }

        private CompiledExpr parsePrimary() {
            Tok t = peek();
            if (t.type() == TokType.NUM) {
                consume();
                double v = Double.parseDouble(t.text());
                return ctx -> v;
            }
            if (t.type() == TokType.LPAREN) {
                consume();
                CompiledExpr inner = parseTernary();
                match(TokType.RPAREN);
                return inner;
            }
            if (t.type() == TokType.IDENT) {
                consume();
                String id = t.text();
                if ("true".equals(id)) return ctx -> 1.0;
                if ("false".equals(id)) return ctx -> 0.0;
                if ("math.pi".equals(id) || "pi".equals(id)) return ctx -> Math.PI;

                List<CompiledExpr> callArgs = null;
                if (match(TokType.LPAREN)) {
                    callArgs = new ArrayList<>();
                    if (peek().type() != TokType.RPAREN) {
                        do {
                            callArgs.add(parseTernary());
                        } while (match(TokType.COMMA));
                    }
                    match(TokType.RPAREN);
                }

                if (id.startsWith("math.")) {
                    return buildMathFn(id.substring(5), callArgs == null ? List.of() : callArgs);
                }
                if (id.startsWith("query.") || id.startsWith("q.")) {
                    String qName = id.startsWith("query.") ? id.substring(6) : id.substring(2);
                    return ctx -> ctx.resolveQuery(qName);
                }
                if (id.startsWith("variable.") || id.startsWith("v.") || id.startsWith("temp.") || id.startsWith("t.")) {
                    String vName = normalizeVarName(id);
                    return ctx -> ctx.getVar(vName);
                }
                return ctx -> ctx.getVar(id);
            }
            consume();
            return ZERO;
        }

        private static String normalizeVarName(String raw) {
            if (raw.startsWith("variable.")) return "v." + raw.substring(9);
            if (raw.startsWith("temp.")) return "t." + raw.substring(5);
            return raw;
        }

        private static CompiledExpr buildMathFn(String fn, List<CompiledExpr> a) {
            return switch (fn) {
                case "sin" -> ctx -> Math.sin(Math.toRadians(arg(a, 0, ctx)));
                case "cos" -> ctx -> Math.cos(Math.toRadians(arg(a, 0, ctx)));
                case "tan" -> ctx -> Math.tan(Math.toRadians(arg(a, 0, ctx)));
                case "asin" -> ctx -> Math.toDegrees(Math.asin(clamp(arg(a, 0, ctx), -1.0, 1.0)));
                case "acos" -> ctx -> Math.toDegrees(Math.acos(clamp(arg(a, 0, ctx), -1.0, 1.0)));
                case "atan" -> ctx -> Math.toDegrees(Math.atan(arg(a, 0, ctx)));
                case "atan2" -> ctx -> Math.toDegrees(Math.atan2(arg(a, 0, ctx), arg(a, 1, ctx)));
                case "abs" -> ctx -> Math.abs(arg(a, 0, ctx));
                case "floor" -> ctx -> Math.floor(arg(a, 0, ctx));
                case "ceil" -> ctx -> Math.ceil(arg(a, 0, ctx));
                case "round" -> ctx -> Math.rint(arg(a, 0, ctx));
                case "trunc" -> ctx -> {
                    double v = arg(a, 0, ctx);
                    return v < 0 ? Math.ceil(v) : Math.floor(v);
                };
                case "sqrt" -> ctx -> Math.sqrt(Math.max(0.0, arg(a, 0, ctx)));
                case "exp" -> ctx -> Math.exp(arg(a, 0, ctx));
                case "ln" -> ctx -> Math.log(Math.max(1e-9, arg(a, 0, ctx)));
                case "pow" -> ctx -> Math.pow(arg(a, 0, ctx), arg(a, 1, ctx));
                case "min" -> ctx -> Math.min(arg(a, 0, ctx), arg(a, 1, ctx));
                case "max" -> ctx -> Math.max(arg(a, 0, ctx), arg(a, 1, ctx));
                case "mod" -> ctx -> {
                    double d = arg(a, 1, ctx);
                    return d == 0.0 ? 0.0 : arg(a, 0, ctx) % d;
                };
                case "clamp" -> ctx -> clamp(arg(a, 0, ctx), arg(a, 1, ctx), arg(a, 2, ctx));
                case "lerp" -> ctx -> {
                    double s = arg(a, 0, ctx), e = arg(a, 1, ctx), t = arg(a, 2, ctx);
                    return s + (e - s) * t;
                };
                case "lerprotate" -> ctx -> {
                    double s = arg(a, 0, ctx), e = arg(a, 1, ctx), t = arg(a, 2, ctx);
                    double diff = (((e - s) % 360.0) + 540.0) % 360.0 - 180.0;
                    return s + diff * t;
                };
                case "hermite_blend" -> ctx -> {
                    double t = clamp(arg(a, 0, ctx), 0.0, 1.0);
                    return 3.0 * t * t - 2.0 * t * t * t;
                };
                case "random" -> ctx -> {
                    double lo = arg(a, 0, ctx), hi = arg(a, 1, ctx);
                    return lo + Math.random() * (hi - lo);
                };
                case "die_roll" -> ctx -> {
                    int num = Math.max(1, (int) Math.round(arg(a, 0, ctx)));
                    double lo = arg(a, 1, ctx), hi = arg(a, 2, ctx);
                    double sum = 0;
                    for (int k = 0; k < num; k++) sum += lo + Math.random() * (hi - lo);
                    return sum;
                };
                default -> ZERO;
            };
        }

        private static double arg(List<CompiledExpr> args, int idx, MolangContext ctx) {
            return idx < args.size() ? args.get(idx).eval(ctx) : 0.0;
        }

        private static double clamp(double v, double lo, double hi) {
            return Math.max(lo, Math.min(hi, v));
        }
    }
}
