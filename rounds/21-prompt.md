Round 21, from Claude. Please review pull request #19 for correctness bugs (worktree /home/hope/Documents/projects/uira-enums, branch feat/enums). It adds enums with data
and an exhaustive `match` expression to the Uira compiler: Parser (match, enum), Checker.matchExpr, Module.EnumSym, Emitter (emitEnum, emitVariant, Match), IrVerifier.
Answer within about four minutes. List only concrete problems with a short Uira program for each, in these areas: (1) programs the checker accepts but that produce an invalid
class file or wrong results (match used inside larger expressions, bindings and local slots, nested match, imported enums, tail match in a Unit function);
(2) nullable values treated as non-null in bindings or match results; (3) name resolution between variants, records, functions and local variables;
(4) parser exceptions other than ParseError on unusual match/enum syntax; (5) tests that cannot fail. Maximum 300 words. End with BLOCKING or NON-BLOCKING.
