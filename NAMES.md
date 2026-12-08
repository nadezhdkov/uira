# Names (first pass)

Codex proposed six words; a quick web search (standard mode, not exhaustive) found no JVM language with these names.
This is not a clearance: a trademark and package-registry check is still needed.

| Name | CLI | Ext | Notes from the search |
|---|---|---|---|
| Sabiá | `sabia` | `.sab` | Brazilian national bird. No language found, but `Sabiá` is also the name of a well-known Brazilian LLM family, which will crowd the search results. |
| Tico | `tico` | `.tico` | A hobby language `ghsoares/Tico` exists (TypeScript, dynamic). |
| Garça | `garca` | `.gar` | Nothing found. The accent is awkward for tooling and for English speakers. |
| Prumo | `prumo` | `.pru` | Nothing found. "Plumb line": correctness. |
| Claro | `claro` | `.clr` | Nothing found, but it is a large telecom brand in Brazil. |
| Rumo | `rumo` | `.rum` | Nothing found, but it is also a large Brazilian logistics company. |

**Decision (owner, 2026-12-08): Uira** (`uira`, `.uira`). From Tupi *uirá*, "bird": short, Brazilian, and a family
resemblance to Harpia without sharing its name. Not `.ui`, which Qt Designer already uses. In Portuguese "ui-RÁ"; the README gives English speakers
"wee-RAH", stress on the last syllable. Closest names in searches: `uiua` (an array language) and `UIR` (a bytecode format).
Prumo (plumb line) was the previous recommendation; Harpyja was rejected because it is too close to Harpia.

Still to do: GitHub, Maven Central, trademark and domain checks, and saying it aloud in English.
