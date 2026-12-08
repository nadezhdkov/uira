Round 20, from Claude. PR #18 (feat/records, /home/hope/Documents/projects/uira-records): Uira records as real Java records (Emitter.emitRecord, Checker record
construction/Member/structural ==, Module record symbols, Parser). Be FAST (answer within ~4 minutes; probe only if needed). Concrete failing programs only:
(1) accepted by the checker but VerifyError/crash/wrong at runtime or invalid class file (indy ObjectMethods args, record attribute, Record with zero components,
recursive record `record Node(next: ?Node)`, records of same name in two packages, record imported in a file of another package, a record named like a Java class in
java.lang, component types like other records / Java classes, hashCode/equals with nullable components); (2) nullness holes (a nullable record component read as
non-null, `p.x` through a ?P, narrowing); (3) name resolution bugs (record vs function vs Java class with same simple name, import of a record that does not exist,
private/pub); (4) vacuous tests. Max 300 words. End with BLOCKING / NON-BLOCKING.
