// Plain automation: runs one flow script under QuickJS.
//
// The app and this program talk over stdin and stdout, one line of JSON each way:
//   first line in:  {"vars":{...},"saved":{...},"run":1,"count":3}
//   a command out:  {"c":"tap","a":{"t":"Send"}}
//   its answer in:  {"ok":true,"v":true}  or  {"ok":false,"why":"..."}
//   when finished:  {"done":true}  or  {"done":true,"error":"..."}
// The script itself is the file named by the second argument. It runs as the body of a function
// whose parameters are the functions below, so it reaches nothing else of this program.
import * as std from "std";

const out = std.out;
const input = std.in;

function send(o) {
  out.puts(JSON.stringify(o) + "\n");
  out.flush();
}

function receive() {
  const line = input.getline();
  if (line === null) throw new Error("the run was ended");
  return JSON.parse(line);
}

function call(c, a) {
  send({ c: c, a: a || {} });
  const r = receive();
  if (!r.ok) throw new Error(r.why);
  return r.v;
}

const init = receive();

const api = {
  open(app) { return call("open", { app: String(app) }); },
  tap(text) { return call("tap", { t: String(text) }); },
  longTap(text) { return call("longTap", { t: String(text) }); },
  type(text) { return call("type", { t: String(text) }); },
  typeInto(name, text) { return call("typeInto", { n: String(name), t: String(text) }); },
  seen(text) { return call("seen", { t: String(text) }); },
  waitFor(text, seconds) {
    return call("waitFor", { t: String(text), s: seconds === undefined ? 10 : Number(seconds) });
  },
  read() { return call("read"); },
  scroll(direction) { return call("scroll", { d: String(direction) }); },
  back() { return call("back"); },
  sleep(ms) { return call("sleep", { ms: Number(ms) }); },
  log(...parts) { return call("log", { m: parts.map(String).join(" ") }); },
  stop(message) { return call("stop", { m: String(message || "") }); },
};

const names = Object.keys(api);
const params = ["vars", "saved", "run", "count", "print", "console"].concat(names);
const source = std.loadFile(scriptArgs[1]);

let program = null;
try {
  program = new Function(...params, source);
} catch (e) {
  send({ done: true, error: "syntax: " + String((e && e.message) || e) });
}

if (program !== null) {
  try {
    program(
      Object.freeze(init.vars), Object.freeze(init.saved), init.run, init.count,
      api.log, { log: api.log }, ...names.map((n) => api[n]));
    send({ done: true });
  } catch (e) {
    send({ done: true, error: String((e && e.message) || e) });
  }
}
