(() => {
  const IDENT_RE = /^[a-zA-Z_äöüÄÖÜß][a-zA-Z0-9_äöüÄÖÜß]*$/;
  const NUMBER_ONLY_RE = /^[+-]?\d+(?:[.,]\d+)?$/;
  const RESERVED_NAMES = new Set(["total", "summe", "ans", "pi", "e"]);

  const FUNCTIONS = {
    sqrt: (args) => {
      if (args.length !== 1 || args[0] < 0) throw new Error("sqrt benötigt eine Zahl >= 0");
      return Math.sqrt(args[0]);
    },
    abs: (args) => {
      if (args.length !== 1) throw new Error("abs benötigt 1 Argument");
      return Math.abs(args[0]);
    },
    floor: (args) => {
      if (args.length !== 1) throw new Error("floor benötigt 1 Argument");
      return Math.floor(args[0]);
    },
    ceil: (args) => {
      if (args.length !== 1) throw new Error("ceil benötigt 1 Argument");
      return Math.ceil(args[0]);
    },
    round: (args) => {
      if (args.length < 1 || args.length > 2) throw new Error("round benötigt 1–2 Argumente");
      const digits = args.length === 2 ? Math.trunc(args[1]) : 0;
      const factor = Math.pow(10, Math.max(0, Math.min(10, digits)));
      return Math.round(args[0] * factor) / factor;
    },
    min: (args) => {
      if (args.length === 0) throw new Error("min benötigt mindestens 1 Zahl");
      return Math.min(...args);
    },
    max: (args) => {
      if (args.length === 0) throw new Error("max benötigt mindestens 1 Zahl");
      return Math.max(...args);
    },
    sum: (args) => args.reduce((a, b) => a + b, 0),
    avg: (args) => {
      if (args.length === 0) throw new Error("avg benötigt mindestens 1 Zahl");
      return args.reduce((a, b) => a + b, 0) / args.length;
    },
  };

  function tokenize(expr) {
    const tokens = [];
    let i = 0;
    while (i < expr.length) {
      const ch = expr[i];
      if (/\s/.test(ch)) {
        i += 1;
        continue;
      }
      if (/[0-9]/.test(ch) || (ch === "." && i + 1 < expr.length && /[0-9]/.test(expr[i + 1]))) {
        let num = "";
        let hasSep = false;
        while (i < expr.length) {
          const c = expr[i];
          if (/[0-9]/.test(c)) {
            num += c;
            i += 1;
          } else if ((c === "." || c === ",") && !hasSep) {
            if (c === "," && (i + 1 >= expr.length || !/[0-9]/.test(expr[i + 1]))) {
              break;
            }
            hasSep = true;
            num += ".";
            i += 1;
          } else {
            break;
          }
        }
        tokens.push({ type: "num", value: Number(num) });
        continue;
      }
      if (/[a-zA-Z_äöüÄÖÜß]/.test(ch)) {
        let ident = "";
        while (i < expr.length && /[a-zA-Z0-9_äöüÄÖÜß]/.test(expr[i])) {
          ident += expr[i];
          i += 1;
        }
        tokens.push({ type: "ident", value: ident });
        continue;
      }
      if ("+-*/%^(),;".includes(ch)) {
        tokens.push({ type: "op", value: ch });
        i += 1;
        continue;
      }
      throw new Error(`Unbekanntes Zeichen: ${ch}`);
    }
    return tokens;
  }

  function evaluateExpression(rawExpr, vars = {}) {
    const tokens = tokenize(rawExpr);
    if (tokens.length === 0) throw new Error("Leerer Ausdruck");
    let pos = 0;

    const peek = () => tokens[pos] || null;
    const consume = () => tokens[pos++];

    function parseExpr() {
      let left = parseTerm();
      while (peek() && peek().type === "op" && (peek().value === "+" || peek().value === "-")) {
        const op = consume().value;
        const right = parseTerm();
        left = op === "+" ? left + right : left - right;
      }
      return left;
    }

    function parseTerm() {
      let left = parsePower();
      while (peek() && peek().type === "op" && (peek().value === "*" || peek().value === "/")) {
        const op = consume().value;
        const right = parsePower();
        if (op === "/") {
          if (right === 0) throw new Error("Division durch 0");
          left = left / right;
        } else {
          left = left * right;
        }
      }
      return left;
    }

    function parsePower() {
      const base = parseUnary();
      if (peek() && peek().type === "op" && peek().value === "^") {
        consume();
        const exp = parsePower();
        return Math.pow(base, exp);
      }
      return base;
    }

    function parseUnary() {
      if (peek() && peek().type === "op" && (peek().value === "+" || peek().value === "-")) {
        const op = consume().value;
        const val = parseUnary();
        return op === "-" ? -val : val;
      }
      return parsePostfix();
    }

    function parsePostfix() {
      let val = parsePrimary();
      while (peek() && peek().type === "op" && peek().value === "%") {
        consume();
        val = val / 100;
      }
      return val;
    }

    function parsePrimary() {
      const tok = peek();
      if (!tok) throw new Error("Unerwartetes Ende");
      if (tok.type === "num") {
        consume();
        return tok.value;
      }
      if (tok.type === "op" && tok.value === "(") {
        consume();
        const val = parseExpr();
        const closing = peek();
        if (!closing || closing.type !== "op" || closing.value !== ")") {
          throw new Error("Fehlende schließende Klammer");
        }
        consume();
        return val;
      }
      if (tok.type === "ident") {
        consume();
        const name = tok.value;
        const lower = name.toLowerCase();
        if (peek() && peek().type === "op" && peek().value === "(") {
          consume();
          const args = [];
          if (!(peek() && peek().type === "op" && peek().value === ")")) {
            while (true) {
              args.push(parseExpr());
              const sep = peek();
              if (sep && sep.type === "op" && (sep.value === ";" || sep.value === ",")) {
                consume();
              } else {
                break;
              }
            }
          }
          const endParen = peek();
          if (!endParen || endParen.type !== "op" || endParen.value !== ")") {
            throw new Error("Fehlende schließende Klammer");
          }
          consume();
          const fn = FUNCTIONS[lower];
          if (!fn) throw new Error(`Unbekannte Funktion: ${name}`);
          return fn(args);
        }
        if (Object.prototype.hasOwnProperty.call(vars, name)) return vars[name];
        if (Object.prototype.hasOwnProperty.call(vars, lower)) return vars[lower];
        if (lower === "pi") return Math.PI;
        if (lower === "e") return Math.E;
        throw new Error(`Unbekannte Variable: ${name}`);
      }
      throw new Error(`Unerwartetes Token: ${tok.value}`);
    }

    const result = parseExpr();
    if (pos < tokens.length) {
      throw new Error(`Unerwartetes Token: ${tokens[pos].value}`);
    }
    if (!Number.isFinite(result)) {
      throw new Error("Ergebnis ist keine gültige Zahl");
    }
    return result;
  }

  function formatNumber(value, useComma = false) {
    if (Object.is(value, -0) || Math.abs(value) < 1e-12) return "0";
    const rounded = Number(value.toPrecision(12));
    let str = String(rounded);
    if (str.includes("e") || str.includes("E")) {
      str = rounded.toString();
    } else if (str.includes(".")) {
      str = str.replace(/\.?0+$/, "");
    }
    return useComma ? str.replace(".", ",") : str;
  }

  function extractExpression(text) {
    const colonIdx = text.lastIndexOf(":");
    if (colonIdx === -1) return text;
    const prev = colonIdx > 0 ? text[colonIdx - 1] : "";
    const next = colonIdx + 1 < text.length ? text[colonIdx + 1] : "";
    // Do not split time/ratio tokens like 14:30; allow `Miete: 850`, `Miete:850`, `Pos 1: 50`.
    if (/[0-9]/.test(prev) && /[0-9]/.test(next)) {
      return text;
    }
    return text.slice(colonIdx + 1).trim();
  }

  function evaluateLines(text) {
    if (!text) return [];
    const lines = text.split(/\r?\n/);
    const vars = {};
    let total = 0;
    let ans = 0;
    let sawComma = false;
    const results = [];

    lines.forEach((rawLine, lineIndex) => {
      const trimmed = rawLine.trim();
      if (!trimmed || /https?:\/\//i.test(trimmed)) return;
      const eqIdx = rawLine.indexOf("=");
      if (eqIdx === -1) return;

      const leftRaw = rawLine.slice(0, eqIdx).trim();
      const rightRaw = rawLine.slice(eqIdx + 1).trim();
      if (!leftRaw) return;
      if (rightRaw.includes("=")) return;

      if (/[0-9],[0-9]/.test(leftRaw) || /[0-9],[0-9]/.test(rightRaw)) {
        sawComma = true;
      }
      const useComma = sawComma;

      const leftLower = leftRaw.toLowerCase();

      // Case 1: variable assignment `name = expression`
      if (IDENT_RE.test(leftRaw) && !RESERVED_NAMES.has(leftLower) && rightRaw.length > 0) {
        try {
          const scope = { total, summe: total, ans, ...vars };
          const val = evaluateExpression(rightRaw, scope);
          vars[leftRaw] = val;
          vars[leftLower] = val;
          ans = val;
          results.push({
            lineIndex,
            kind: "assign",
            expression: `${leftRaw} = ${rightRaw}`,
            value: val,
            formatted: formatNumber(val, useComma),
            rawLine,
          });
        } catch {
          // Ignore non-math lines containing '='
        }
        return;
      }

      // Case 2: calculation `expression =`, `Bezeichnung: expression =` or `... = previousNumber`
      if (rightRaw.length === 0 || NUMBER_ONLY_RE.test(rightRaw)) {
        const exprCandidate = extractExpression(leftRaw);
        if (!exprCandidate) return;
        const exprLower = exprCandidate.toLowerCase();
        try {
          const scope = { total, summe: total, ans, ...vars };
          const val = evaluateExpression(exprCandidate, scope);
          const formatted = formatNumber(val, useComma);
          ans = val;
          if (exprLower !== "total" && exprLower !== "summe" && exprLower !== "ans") {
            total += val;
          }
          results.push({
            lineIndex,
            kind: "eval",
            expression: leftRaw,
            value: val,
            formatted,
            rawLine,
            needsUpdate: rightRaw !== formatted,
          });
        } catch {
          // Ignore normal text lines
        }
      }
    });

    return results;
  }

  function applyLineResults(text) {
    const entries = evaluateLines(text);
    if (entries.length === 0) return text;
    const byLine = new Map(entries.filter((e) => e.kind === "eval").map((e) => [e.lineIndex, e]));
    const lines = text.split(/\r?\n/);
    return lines
      .map((line, idx) => {
        const entry = byLine.get(idx);
        if (!entry) return line;
        const eqIdx = line.indexOf("=");
        const left = line.slice(0, eqIdx).trimEnd();
        return `${left} = ${entry.formatted}`;
      })
      .join("\n");
  }

  function evaluateQuickInput(text) {
    const rawLines = (text || "").split(/\r?\n/).map((l) => l.trim()).filter(Boolean);
    if (rawLines.length === 0) return null;
    const vars = {};
    let total = 0;
    let ans = 0;
    let sawComma = false;
    let lastVal = null;

    for (const line of rawLines) {
      if (/[0-9],[0-9]/.test(line)) sawComma = true;
      const eqIdx = line.indexOf("=");
      if (eqIdx !== -1) {
        const leftRaw = line.slice(0, eqIdx).trim();
        const rightRaw = line.slice(eqIdx + 1).trim();
        const leftLower = leftRaw.toLowerCase();
        if (IDENT_RE.test(leftRaw) && !RESERVED_NAMES.has(leftLower) && rightRaw.length > 0) {
          const val = evaluateExpression(rightRaw, { total, summe: total, ans, ...vars });
          vars[leftRaw] = val;
          vars[leftLower] = val;
          ans = val;
          lastVal = val;
        } else {
          const exprCandidate = extractExpression(leftRaw);
          const exprLower = exprCandidate.toLowerCase();
          const val = evaluateExpression(exprCandidate, { total, summe: total, ans, ...vars });
          ans = val;
          if (exprLower !== "total" && exprLower !== "summe" && exprLower !== "ans") {
            total += val;
          }
          lastVal = val;
        }
      } else {
        const exprCandidate = extractExpression(line);
        const lower = exprCandidate.toLowerCase();
        const val = evaluateExpression(exprCandidate, { total, summe: total, ans, ...vars });
        ans = val;
        if (lower !== "total" && lower !== "summe" && lower !== "ans") {
          total += val;
        }
        lastVal = val;
      }
    }

    if (lastVal === null) return null;
    return {
      value: lastVal,
      formatted: formatNumber(lastVal, sawComma),
      isSingleLine: rawLines.length === 1,
    };
  }

  const api = {
    evaluateExpression,
    evaluateLines,
    applyLineResults,
    evaluateQuickInput,
    formatNumber,
  };
  if (typeof module !== "undefined" && module.exports) {
    module.exports = api;
  }
  if (typeof window !== "undefined") {
    window.GetItDoneMath = api;
  }
})();
