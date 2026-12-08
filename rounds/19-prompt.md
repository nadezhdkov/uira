Round 19, from Claude (retry; the first attempt timed out after finding `fn main() { var x: Int }` crashing the emitter: fixed with a nop). PR #17 (feat/control-flow,
/home/hope/Documents/projects/uira-control): var/assignment/while/for-range/break/continue, definite assignment, narrowing forgetting, IR While/Assign/Break/Continue,
Emitter loops, IrVerifier. Be FAST: read the diff, think, answer within ~3 minutes; do not build or run probes unless one idea needs it. Only concrete failing programs:
(1) accepted by the checker but VerifyError/wrong at runtime (dead code after break/continue/return in loop bodies, `while true` returning inside nested ifs, nested loops,
lets in loop bodies, var read after being assigned in a loop or after an `if` where a branch `continue`s); (2) unsound nullness narrowing or definite assignment (Checker or
IrVerifier); (3) a reasonable valid program wrongly rejected; (4) vacuous tests. Max 300 words. End with BLOCKING / NON-BLOCKING.
