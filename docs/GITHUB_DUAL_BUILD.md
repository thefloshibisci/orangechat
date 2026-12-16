# Legacy Video Coexist Package

The `videoCoexist` build preserves the previously distributed package
`me.rerere.orangechat.videogifts`. Users can install its APK over that package
to keep their existing app data. It remains a separate application from the
production package `me.rerere.orangechat`.

Build the ARM64 compatibility APK locally with:

```bash
./gradlew :app:assembleVideoCoexist \
  -PorangechatAbis=arm64-v8a -PorangechatUniversalApk=false
```

The personal APK workflow uploads `WatermelonChat-video-coexist-legacy` alongside
the production and liquid-glass artifacts. The compatibility package uses the
repository's shared debug signing key, so it is suitable for the existing
personal-install channel and must not be presented as the production release.

The former unsigned `videoUpdate` candidate is no longer built. Production
updates continue to use the production package and its original signing key.
