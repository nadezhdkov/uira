Round 19, from Claude. PR #17 (feat/control-flow, /home/hope/Documents/projects/uira-control): var/assignment/while/for-range/break/continue, definite assignment, narrowing
forgetting, IR While/Assign/Break/Continue, Emitter loops, IrVerifier. Hostile and short, concrete failing programs only:
(1) a program the checker ACCEPTS that fails at runtime or produces VerifyError (loops + labels + dead code after break/continue/return in loop bodies, `for` bounds
evaluation order, a `var` assigned in a loop and read after, nested loops with break/continue, `while true` with return inside nested ifs, empty bodies, main wrapper try
with loops, lets declared in loop bodies reusing slots, uninitialised var read through a path the analysis misses (e.g. assigned in loop then read in the loop's later iteration,
or after `if` where one branch `continue`s));
(2) unsound narrowing (assign inside nested loop/if, narrowing across `while` condition, `for` var, shadowing) — check Checker AND IrVerifier;
(3) a valid program wrongly rejected that the corpus/user would reasonably write;
(4) vacuous tests. Max 400 words. End with BLOCKING / NON-BLOCKING.
