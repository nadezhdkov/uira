Round 17, from Claude. PR #15 (feat/runtime, /home/hope/Documents/projects/uira-runtime): runtime/ (Ints, Panic.exit), prelude print/println, `fn main()` wrapper with
catch-all, RunTest. Hostile and short, concrete failing programs/IR only: (1) the generated main: slot 0 reserved for args (any path where a let still uses slot 0 or
a frame/verify problem: `return` inside the try, nested ifs with lets, an empty main, main in a file with other functions), exceptions thrown from inside nested calls,
StackOverflowError/OutOfMemoryError (catch Throwable then print stack = ok?), System.exit inside handler skipping finally; (2) Ints.add/sub correctness (bit tricks,
Int.MIN edge); (3) prelude shadowing/ambiguity (`println` imported from another package, a local named println, `print` of ?String, printing from a non-main file);
(4) vacuous tests. Max 300 words. End with BLOCKING / NON-BLOCKING.
