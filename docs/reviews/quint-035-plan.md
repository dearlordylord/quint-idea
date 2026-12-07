# Quint 0.35 implementation plan

Goal: support current Quint syntax and native execution while preserving the existing IntelliJ PSI architecture. Work is tracked in [issue 11](https://github.com/dearlordylord/quint-idea/issues/11).

## Delivery units

1. Pin the compiler contract to 0.35.0 and capture failing editor cases. Compare the embedded grammar against the checksum-pinned official source with a reproducible adapter.
2. Update ANTLR, direct module-item traversal, contextual property highlighting, completion and documentation. Preserve `invariant` and `observation` as valid names. Exercise declarations, imports, rename, usages, `leadsTo` precedence and all call forms, trailing comments and recovery.
3. Preserve CLI JSON failure messages. Recheck immutable import snapshots, diagnostics, cancellation and expression mapping with the real standalone binary. Keep ordinary tests independent of CLI installation.
4. Extend native Test/Run with TypeScript or Rust, seeds and ITF output. Add invariant and observation selection to Run. Add Verify with Apalache, TLC and Veil, including backend-specific methods and Lean proof paths. Retain legacy configuration defaults.
5. Run native positive and negative verification through TLC. Run the full real-CLI gate, source-only tests, plugin build and binary compatibility verifier. Inspect the settings in the running sandbox IDE.
6. Review the combined source independently, correct proven findings, and publish the observed results in the issue and decision trail.

## Data ownership

- The official grammar owns language syntax. `ci/sync-quint-grammar.py` owns the four Java action adaptations and editor trivia changes.
- Shared PSI helpers own module declaration traversal. ANTLR-inserted recovery tokens consume no PsiBuilder input.
- `QuintVocabulary` owns keyword and builtin completion data. Qualifier PSI owns contextual highlighting.
- `QuintTypecheckResult` owns the optional failure message received at the external process boundary.
- The run configuration owns persisted choices. Separate simulation and verification backend enums prevent one backend family entering the other workflow. A Veil method selection controls the visible and emitted options.
- Native IntelliJ process handlers continue to own console output, termination and cancellation tracking.

## Checks and limits

Every implementation unit ends with its behavior check. New regressions must fail on the previous behavior. The final gate includes actual native TLC success and invariant violation. Veil command construction and preflight reporting are tested; Veil solver execution and Lean proofs require separate setup and remain unverified here.

The opt-in real-CLI gate provisions Quint's pinned Apalache distribution for TLC on first use. It requires Java 21 and network access. Ordinary `test` without `QUINT_TEST_EXECUTABLE` excludes the external fixtures.

The implementation keeps ANTLR plus JFlex and adds no Node runtime requirement. Broader semantic symbol coloring and expression-level completion remain separate features. The initial task produced the locally verified implementation. The subsequent authorized 0.6.0 release publishes it through the maintainer's custom repository and JetBrains Marketplace; see `README_DEV.md` for the release procedure.

Working checklist: `.audit/quint-035.todo.md`. Decision trail: `.audit/quint-035.tsv`. Detailed logs remain beside the trail. `TASKS.md` is historical and stays unchanged.
