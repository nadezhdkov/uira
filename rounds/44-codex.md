**No remaining BLOCKING issues found in this review.**

- Accessor collisions now produce U0207 for matching getters/setters, including inherited public fields. Both regression tests are registered.
- Nested class type variables now trigger U0901, including declarations reached through a specialized child interface. The new test covers that path.
- The earlier inheritance, descriptor-group, default-conflict, and varargs fixes remain intact.

Static review only; tests were inspected, not executed. No files changed.