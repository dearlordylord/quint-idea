# Dev

## Build & Test
```bash
./gradlew test
./gradlew runIde        # launch IDE sandbox
```

## Publish
Bump `pluginVersion` in `gradle.properties` and move the Unreleased changelog into the matching version. Keep signing keys outside the repository in `QUINT_IDEA_SIGNING_DIR`, containing `private.pem` and `chain.crt`. With JDK 21 and the pinned external CLI, run:
```bash
./gradlew check realCliTest buildPlugin verifyPlugin signPlugin verifyPluginSignature
```

Distribute only the verified `*-signed.zip`. Record its SHA-256 and candidate commit. Publish that archive and the public certificate as GitHub Release assets. Never upload the private key.

After CI and the signed artifact checks pass, submit to Marketplace:

```bash
source .env && export PUBLISH_TOKEN && ./gradlew publishPlugin
```

`publishPlugin` requires signature verification. Read back the Marketplace update state; upload acceptance does not establish approval.

The shared custom feed is `https://idea.dearlordylord.com/updatePlugins.xml`. Its source is `docs/updatePlugins.xml` in `dearlordylord/bend-idea`; Cloudflare Pages deploys that repository's `master` branch. Add or update the Quint entry only after its signed Release asset is anonymously downloadable. Preserve the Bend entry, copy metadata from the packaged descriptor, and check the live custom-domain and `bend-idea-plugins.pages.dev` feeds after deployment.
