- **P2 — A record named `print` or `println` silently calls the prelude instead of its constructor.** In [Checker.java:416](/home/hope/Documents/projects/uira-records/prototype/src/uirac/Checker.java:416), prelude resolution precedes record construction, and `isDeclared()` checks only functions.

  Concrete reproducer:
  ```uira
  package demo
  record print(x: Int)
  fn main() {
      print(7)
  }
  ```

  Confirmed using the built compiler: diagnostics are empty; the IR contains `Print`, and executing the emitted class prints `7`. The declared record constructor should construct `demo.print` without output. Include record symbols when deciding whether a user declaration shadows the prelude.

**BLOCKING**