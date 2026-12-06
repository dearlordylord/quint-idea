# Quint ecosystem compatibility review

Reviewed on 2026-12-06. This is a source comparison and proposed backlog. No plugin implementation or CLI compatibility tests were changed or run.

## Baseline and sources

The plugin's real-CLI contract pins Quint 0.32.0 in `ci/quint-test-toolchain.properties`. Its embedded grammar cites commit `a60cc3b6ac006ce67c495619c9dd252ec62c9e27`. A pinned CLI version does not establish that the embedded grammar matches that release.

The latest stable compiler is [Quint 0.35.0, released 2026-11-27](https://github.com/quint-co/quint/releases/tag/v0.35.0). The supplied [tree-sitter-quint project](https://github.com/LegacyCodeHQ/tree-sitter-quint) targets Quint 0.34.0 according to its current README. The official repository now lives at `quint-co/quint`; old `informalsystems/quint` links redirect.

Primary references:

- [Official 0.35 grammar](https://github.com/quint-co/quint/blob/v0.35.0/quint/src/generated/Quint.g4).
- [0.34 release notes](https://github.com/quint-co/quint/releases/tag/v0.34.0).
- [0.33 release notes](https://github.com/quint-co/quint/releases/tag/v0.33.0) and [0.33.1 fixes](https://github.com/quint-co/quint/releases/tag/v0.33.1).
- [Tree-sitter grammar](https://github.com/LegacyCodeHQ/tree-sitter-quint/blob/main/grammar.js), [highlight queries](https://github.com/LegacyCodeHQ/tree-sitter-quint/blob/main/queries/highlights.scm), and [validation procedure](https://github.com/LegacyCodeHQ/tree-sitter-quint/blob/main/DEVELOPMENT.md).

## Required compatibility work

| Priority | Evidence in this plugin | Required change and acceptance evidence |
| --- | --- | --- |
| P0 | `Quint.g4` lacks `INVARIANT` and `OBSERVATION` qualifiers. JFlex, token types, and `QuintVocabulary` also lack them. | Support `invariant safe = ...` and `observation reached = ...` throughout parsing, completion, highlighting, navigation, rename, outline, and documentation. These remain valid identifiers in other contexts. Test both declarations and ordinary names, including imports. Do not add them to dot-callable qualifiers. |
| P0 | The embedded grammar lacks `LEADS_TO` in expressions, normal calls, dot calls, operators, and reserved identifiers. | Add `leadsTo` with official precedence between `iff` and `implies`, plus completion and documentation. Check infix, function, and dot forms and rejected identifier use. This is an existing grammar gap; its introduction version was not established by this review. |
| P0 | `module` contains `documentedDeclaration*`. Official grammar uses `moduleItem*`, where each item is a doc comment or declaration. `QuintPsiUtils` and `QuintPsiShape` explicitly traverse the old wrapper. | Accept a doc comment immediately before `}` and preserve declarations after errors near doc comments. Migrate PSI traversal together with the grammar. Check outline, imports, scope, navigation, rename, completion, and parser tree fixtures. Preserve Java actions, hidden-channel whitespace/comments, EOF comment support, and the special DOCCOMMENT treatment. |
| P0 | All real-CLI tests exercise 0.32.0. | Add a 0.35.0 compatibility gate and rerun diagnostics, snapshot imports, execution selection, cancellation, and the expression-type probe before changing the primary pin. State the supported version range. Retain a 0.32 gate if backward compatibility remains a product requirement. |
| P1 | `QuintTypecheckResult` ignores the top-level `message`; `QuintCliToolRunner` uses a generic stderr fallback for failures without diagnostics. | Preserve and show the failure reason introduced in 0.35 `--out` JSON. Keep location-based errors and process failures distinct. Verify actual 0.35 output before changing the parser contract. |

The new property declarations are collected automatically by `run` and `verify` in 0.34. This changes execution semantics even without adding flags to our UI. Users with an old configured CLI need a clear version explanation rather than unexplained external syntax errors. [Source: 0.34 release](https://github.com/quint-co/quint/releases/tag/v0.34.0).

## Execution product work

`QuintRunConfiguration` currently supports TEST and RUN and forces `--backend typescript`. Existing native execution already exists despite the deferred section in `TASKS.md`.

1. Extend RUN with invariant selection, `--no-invariant`, `--observation`, seed, and trace export. Explain that explicit invariants replace automatically collected declarations. Preserve the `observed` result and unsuccessful observation search exit status. The 0.34 release deprecates `--witnesses`; new UI should use observations. [Source](https://github.com/quint-co/quint/releases/tag/v0.34.0).
2. Add a separate VERIFY configuration with backend-specific options. Quint 0.35 adds Veil compiled checking, symbolic checking, inductive invariants, synthesis, and Lean proofs. Expose common verification first, then advanced options and Veil setup/status. This is a new product capability rather than a parser compatibility fix. [Source](https://github.com/quint-co/quint/releases/tag/v0.35.0).
3. Offer Rust as a selectable RUN/TEST backend after real subprocess validation. Release 0.34 removes its previous 64-bit integer limitation. Account for evaluator setup and seed differences across versions. Existing TypeScript execution remains supported. [Source](https://github.com/quint-co/quint/releases/tag/v0.34.0).
4. Check that a test configuration selecting no definitions reports failure. Quint 0.34 corrects the earlier successful exit for this case. [Source](https://github.com/quint-co/quint/releases/tag/v0.34.0).

## What to borrow from tree-sitter-quint

Keep ANTLR plus JFlex. The supplied parser does not supply compiler type/effect checking, and replacing PSI would require rebuilding the plugin's existing navigation, refactoring, imports, and source intelligence. No requirement found in this review justifies that replacement.

Borrow differential validation instead. Its development workflow compares tokenization, syntax acceptance, and source-spanned parse structures against a pinned official parser. Adapt selected regression cases for operator precedence, nested definitions, contextual identifiers, doc comments, incomplete buffers, Unicode/CRLF, and edit recovery. Keep intentional editor tolerance separate from compiler acceptance. The project's scanner also recomputes whole-file recognition after edits; tree-sitter alone is not evidence of an incremental performance improvement. [Source](https://github.com/LegacyCodeHQ/tree-sitter-quint/blob/main/DEVELOPMENT.md).

Its highlight queries distinguish functions, parameters, fields, types, constructors, and modules. Our `QuintSyntaxHighlighter` mostly classifies lexical tokens and identifier capitalization. PSI-based semantic highlighting is a useful later improvement. Contextual `invariant` and `observation` highlighting belongs in that layer. [Source](https://github.com/LegacyCodeHQ/tree-sitter-quint/blob/main/queries/highlights.scm).

Quint 0.35 adds `unwrap` and `filterMap` to imported `basicSpells`. They are library definitions, not universal builtins. Verify imported completion/navigation for them rather than adding unconditional entries to `QuintVocabulary`. [Source](https://github.com/quint-co/quint/blob/v0.35.0/examples/spells/basicSpells.qnt).

## Recommended delivery order

First ship grammar, PSI, vocabulary, highlighting, and 0.35 CLI compatibility together. Then extend property-aware simulation and failure reporting. Add verification configurations and selectable execution backends as separate implementation units. Current implementation is tracked in [issue 11](https://github.com/dearlordylord/quint-idea/issues/11); `TASKS.md` remains historical.
