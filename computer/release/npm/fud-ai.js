#!/usr/bin/env node
// Starts the fud-ai program for this computer. npm installs it as one of the optional packages.
"use strict";
const { spawn } = require("node:child_process");
const { constants } = require("node:os");

const name = `fud-ai-${process.platform}-${process.arch}`;
// One of them has a scope in front of its name.
const part = Object.keys(require("./package.json").optionalDependencies).find((known) => known.split("/").pop() === name);
const file = process.platform === "win32" ? "fud-ai.exe" : "fud-ai";

let program;
try {
  program = require.resolve(`${part}/${file}`);
} catch {
  console.error(part
    ? `The part of Fud AI for this computer (${part}) is missing. Install fud-ai again, without leaving out optional packages.`
    : `Fud AI has no program for ${process.platform} on ${process.arch}. It runs on macOS, Windows and Linux, on x64 and arm64.`);
  process.exit(1);
}

const child = spawn(program, process.argv.slice(2), { stdio: "inherit" });
child.on("error", (error) => {
  console.error(`Fud AI couldn't start: ${error.message}`);
  process.exit(1);
});
// Ctrl+C reaches the program by itself; it decides when to leave.
process.on("SIGINT", () => {});
for (const signal of ["SIGTERM", "SIGHUP"]) process.on(signal, () => child.kill(signal));
child.on("exit", (code, signal) => process.exit(code ?? 128 + (constants.signals[signal] ?? 0)));
