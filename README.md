# DroidWing

Android 用の EPWING 辞書ビューアです。手持ちの EPWING 辞書（CD-ROM 辞書など）を
スマートフォンで引けます。EPWING 辞書がなくても、Wikipedia などの Web 辞書を
登録して使えます。

- 対応 OS: Android 8.0 以降
- 料金: 無料（広告なし）

## インストール

DroidWing は Google Play では配布していません。APK ファイルをダウンロードして
インストールします。

1. Android 端末のブラウザでこのページを開き、
   **[最新リリース](../../releases/latest)** を開きます。
2. 「Assets」にある `DroidWing-x.y.z.apk` をタップしてダウンロードします。
3. ダウンロードの完了通知、または「ファイル」アプリの「ダウンロード」から
   APK をタップします。
4. 「この提供元のアプリのインストールは許可されていません」と表示されたら、
   「設定」をタップし、「この提供元のアプリを許可」をオンにして戻ります。
5. 「インストール」をタップします。

> [!NOTE]
> 端末によっては、Google Play プロテクトが「不明なアプリ」として確認を
> 求めることがあります。表示された場合は「詳細」→「インストールする」を
> 選んでください。

### アップデート

新しいバージョンの APK を同じ手順でインストールすると、データを残したまま
上書きされます。以前の DroidWing 0.9（有料版）を使っている場合も、
アンインストールせずにそのまま上書きできます。

新しいバージョンを自動で確認したい場合は、GitHub のリリースを監視できる
[Obtainium](https://github.com/ImranR98/Obtainium) にこのページの URL を
登録してください。

### 公式版の確認

公式版の APK は、このリポジトリの Releases でのみ配布しています。
公式版は次の証明書で署名されています（SHA-256 フィンガープリント）。

```
45:70:62:3D:22:55:8B:A9:9B:CE:CD:CE:FF:21:DD:FA:8F:08:C1:E9:6C:19:97:FE:AD:BA:09:2F:D7:AD:30:BD
```

Android では [AppVerifier](https://github.com/soupslurpr/AppVerifier) などのアプリで、
PC では Android SDK の `apksigner verify --print-certs DroidWing-x.y.z.apk` で
確認できます（コロンの有無や大文字・小文字の違いは無視してください）。
値が異なる APK は公式版ではありません。

## 使い方

### Web 辞書

最初から Wikipedia が登録されています。検索欄に単語を入力するだけで使えます。
ほかの Web 辞書（Wiktionary、Cambridge Dictionary など）は、「辞書」タブの
「Web辞書」から追加できます。

### EPWING 辞書

1. 辞書のフォルダー（`CATALOG` または `CATALOGS` ファイルを含むフォルダー）を
   丸ごと端末にコピーします。PC と USB ケーブルでつなぐか、SD カードを使います。
   コピー先は、たとえば `Download/EPWING/` のような分かりやすい場所で構いません。
2. アプリの「辞書」タブで「フォルダを追加」をタップし、コピーしたフォルダーを
   選びます。「全ファイルへのアクセス」の許可を求められたら許可します。
3. 「辞書を検出」をタップします。

外字・付録データ（appendix）がある場合は、辞書と同じ場所に
`<辞書フォルダ名>_appendix` という名前のフォルダーで置いてください。

詳しい使い方は、アプリの「設定」→「使い方」でも確認できます。

## 開発者の方へ

ビルド・テスト・リリースの方法は [docs/development.md](docs/development.md) を
参照してください。DroidWing 1.0 は、DroidWing 0.9（2012 年、Eclipse/Ant）を
Gradle・Kotlin・Jetpack Compose へ移植したものです。

## ライセンス

DroidWing のソースコードは 3 条項 BSD ライセンス（BSD-3-Clause）で公開して
います。全文は [`LICENSE`](LICENSE) を参照してください。

ビルド時に取得する EB Library は © Motoyuki Kasahara による、同じく 3 条項
BSD 形式のライセンスで配布されています（取得したソースの `COPYING`、および
アプリ内のライセンス表示 `app/src/main/res/raw/eb_license.txt` を参照）。

## 再頒布・改変について

ライセンス（BSD-3-Clause）の範囲で自由に改変・再頒布できます。
ただし、改変版をビルドして配布する場合(APKの配布など)は次の点を守ってください。

- アプリ名の中に「DroidWing」の文字列を含めない
- アプリケーション ID（`com.aokabi.android.droidwing`）を変更する
- アイコンを変更する

ソースコードには上記の制限はありません。
