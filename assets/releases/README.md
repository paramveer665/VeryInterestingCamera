# Versioned Release APKs

This directory stores versioned release APKs built automatically by GitHub Actions CI/CD so you can download any release straight from the repository.

Layout:
```text
assets/releases/
└── v<version>/
    ├── VeryInterestingCamera-v<version>-release.apk
    └── SHA256SUMS.txt
```

This index table is regenerated automatically on every CI/release build.
