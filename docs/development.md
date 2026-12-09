# 開発者向けドキュメント

DroidWing のビルド・テスト・リリースの方法です。アプリのインストール方法は
[README](../README.md) を参照してください。

## モジュール構成

| モジュール | 内容 |
|-----------|------|
| `:eb`  | EB Library（C）の JNI ブリッジと、小さな Kotlin API（`EbBook`）。 |
| `:app` | アプリ本体。Compose UI、Room（辞書・履歴・ブックマーク・メモ）、DataStore（設定）。 |

## EB Library について

EB Library のソースコードはこのリポジトリには含まれていません。ビルド時
（CMake の configure 時）に、
[mistydemeo/eb](https://github.com/mistydemeo/eb) からタグ `v4.4.1` の
アーカイブを取得し、SHA-256 を検証したうえで無改変のまま使用します
（`eb/src/main/cpp/CMakeLists.txt` の `FetchContent_Declare`）。

- `configure` が生成するヘッダー（`config.h`・`sysdefs.h`・`build-post.h`）は
  Android/Linux/macOS 向けに用意したものを `eb/src/main/cpp/libeb-config/`
  に置いています。
- 初回ビルドにはネットワーク接続が必要です。オフラインでビルドする場合は、
  展開済みのソースを指定してください。

  ```sh
  cmake ... -DFETCHCONTENT_SOURCE_DIR_LIBEB=/path/to/eb-4.4.1
  ```

## ビルド

Android Studio でプロジェクトを開き `app` 構成を実行するか、シェルから次を
実行します。

```sh
./gradlew :app:assembleDebug
```

必要なもの: JDK 21、Android SDK platform 37、NDK 30.0.16248370、CMake 4.1.2
（NDK と CMake は初回同期時に Android Studio がインストールします）。
`local.properties` に SDK の場所（`sdk.dir=...`）を記述してください。

## テスト

```sh
./gradlew test
```

`:eb` と `:app` の JVM テストは、ホスト向けにビルドした JNI ライブラリを使い、
`dict/` 内の辞書に対して実際のネイティブコードを実行します（Linux/macOS で
C コンパイラ、CMake、Ninja、zlib ヘッダーが必要です）。辞書が必要なテストは、
辞書がない場合はスキップされます。辞書データはリポジトリに含まれていません。

## 辞書を adb で転送する

開発中は、辞書フォルダー（`CATALOG`/`CATALOGS` を含むもの）を adb でアプリ用
フォルダーに直接転送できます。

```sh
adb push dict/<辞書名> /sdcard/Android/data/com.aokabi.android.droidwing/files/dictionaries/
```

その後、アプリの「辞書」タブで「辞書を検出」をタップします。外字・付録データ
（appendix）は `<辞書名>_appendix` という名前の隣接フォルダーに置きます。

## リリース

### 署名

プロジェクトのルートに `keystore.properties` を作成します（git 管理外です）。

```properties
storeFile=/path/to/release.keystore
storePassword=...
keyAlias=...
keyPassword=...
```

DroidWing 0.9 と同じ鍵（エイリアス `aokabi`）で署名します。鍵が変わると、
既存ユーザーが上書きアップデートできなくなります。署名証明書の SHA-256 は
次のとおりです。

```
45:70:62:3D:22:55:8B:A9:9B:CE:CD:CE:FF:21:DD:FA:8F:08:C1:E9:6C:19:97:FE:AD:BA:09:2F:D7:AD:30:BD
```

### 手順

1. `app/build.gradle.kts` の `versionCode` を上げ、`versionName` を更新する
   （`versionCode` を上げないと上書きインストールできません）。
2. 署名済み APK をビルドし、署名を確認する。`distApk` タスクは release APK を
   ビルドし、`app/build/dist/DroidWing-<versionName>.apk` にコピーします。

   ```sh
   ./gradlew :app:distApk
   apksigner verify --print-certs app/build/dist/DroidWing-1.0.0.apk
   ```

3. その APK を GitHub Releases に添付する。

   ```sh
   gh release create v1.0.0 app/build/dist/DroidWing-1.0.0.apk --title "DroidWing 1.0.0" --notes "..."
   ```
