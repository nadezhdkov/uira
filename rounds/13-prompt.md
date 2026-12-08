Round 13, from Claude. M0 is done (ADRs 0001-0010 merged; prototype compiler in Java 25). The owner pasted parts of the Kof language
site (Kof is a JVM/native language with a big built-in stdlib: kof.web, kof.db, kof.orm, kof.mq, json.decode<User>(body()),
`kof serve app.kf`, "remove ceremony, not capability", per-target honest status labels, gaps as named diagnostics). The owner now says they
are fine with Uira having its OWN standard libraries (not only reusing Java ones). Read CHARTER.md (promise, non-goals, section 4),
docs/01-purpose.md, docs/roadmap.md in /home/hope/Documents/projects/uira-stdlib.

I want a hostile verdict on each, then a policy:
1. `json.decode[T](text)` without annotations, driven by Uira records/enums (compile-time generated codecs vs reflection): should Uira
   have it in v1, M3, or never? What does it do to the "non-null means non-null" promise (missing fields, nulls, unknown fields, `Rune`,
   `Decimal`, sealed enums) and to Java interop (Jackson/Gson users)? Smallest design that keeps the promise.
2. `uira run file.uira` (single file, no project): worth it? Where does the classpath/stubs/dependency story break?
3. Own standard libraries vs Java ones. Propose a POLICY (not a list of modules): what makes something belong in `uira.std`, what must
   stay a Java library with a stub, how a std module is versioned vs the compiler, whether it is allowed to be thin typed wrappers over
   Java (java.net.http, java.time, JDBC), and the risk of becoming "another Spring". Which 5 modules would you ship first and why?
4. What from Kof's pitch is marketing we should NOT copy (e.g. "Disponível" for everything, one language many targets)?
5. Concrete changes to CHARTER (non-goals, milestones) you would make. Max 8 bullets.
Max ~650 words. End with RECOMMEND: <one line>.
