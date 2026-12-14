# CLAUDE.md（Claude Code 向けの必須ルール）

このリポジトリ（`Haruki41/github-study`）での開発は、下記の手順を**例外なく**守る。
ユーザーが「コミットして push して」と頼んだ場合も、この手順に従う（`main` への直接 push はしない）。

## 1. 作業の流れ（必ずこの順）
1. **Issue を作る（または既存 Issue を確認する）**。Issue なしで作業を始めない。
2. **ブランチを切る**。必ず最新の `main` から作成する。
3. 変更を**ブランチ上で**コミットする。
4. **ブランチを push し、PR を作る**。PR 本文に `Closes #番号` を書く。
5. **マージはユーザーが確認してから**。Claude が勝手にマージしない。
6. マージ後は `main` を最新にし、作業ブランチを削除する。

## 2. 禁止事項
- `main` への直接コミット・直接 push・強制 push（`--force`）。
- Issue 番号のないブランチを作ること。
- ユーザーの許可なく PR をマージすること、ブランチ保護や Ruleset を変更・解除すること。
- フック（`--no-verify`）や署名の回避。

### 機械的なガード（hooks）
`.claude/settings.json` と `.claude/hooks/guard-main.sh` が、上の禁止事項を Claude Code のツール実行前に検査する。
- ブロック：`main` への push、`main` 上での commit / push、force push、`--no-verify` など。
- 実行前に確認：Ruleset・ブランチ保護を変更する `gh api`（POST / PUT / PATCH / DELETE）。
- コミットメッセージにコマンド風の文字列（`--force` など）を含めると誤検知することがある。長いメッセージは `git commit -F ファイル` で渡す。
- hooks はセッション開始時に読み込まれる。変更後は Claude Code を再起動する。
- ブロックされたら回避せず、手順（Issue、ブランチ、PR）を守り直す。

## 3. ブランチ名
`<種類>/<Issue番号>-<英小文字とハイフンの短い説明>`

| 種類 | 用途 | 例 |
|---|---|---|
| `feature` | 機能の追加 | `feature/12-add-card-api` |
| `fix` | 不具合の修正 | `fix/15-card-position-bug` |
| `docs` | ドキュメントのみ | `docs/18-update-readme` |
| `chore` | 設定・環境・雑務 | `chore/1-dev-workflow-rules` |

## 4. Issue
- テンプレート（`.github/ISSUE_TEMPLATE/`）に沿って、「背景」「やること」「完了条件」を書く。
- タイトルは「何をするか」が分かる日本語にする。
- 1 Issue = 1 目的。大きい場合は分割する。

## 5. コミットメッセージ
- 日本語で、1行目に要約（何をしたか）を書く。必要なら空行のあとに理由・補足を書く。
- 1つのコミットには1つの目的だけを含める。
- シークレット（パスワード・トークン・`.env`）をコミットしない。

## 6. PR
- タイトルは Issue と同じ粒度で、何をしたか分かるようにする。
- 本文は PR テンプレートに沿い、`Closes #番号` を必ず入れる。
- 確認方法（動かした手順・結果）を書く。確認していないことは「未確認」と書く。

## 7. 開発サーバーのポート（厳守）
動作確認のためにサーバーを起動するときは、**必ず次のポートで動かす**。別ポートでの起動は、一時的であっても禁止。

| サーバー | ポート |
|---|---|
| バックエンド（Spring Boot） | **8080** |
| フロントエンド（Vite） | **5173** |

- 画面は `/api` を 8080 へ転送する設計のため、別ポートでは動かない。
- **ポートが競合（使用中）の場合は、必ずそのポートの持ち主を停止してから、決められたポートで起動する。** 別ポートへ逃げない。
- 起動・停止は、スキル `dev-servers`（`.claude/skills/dev-servers/SKILL.md`）の手順で、スクリプトを使う。
  - 起動：`powershell -NoProfile -ExecutionPolicy Bypass -File scripts/dev-servers.ps1 -Action start`
  - 停止：同じスクリプトを `-Action stop`、状況確認は `-Action status`
  - 確認で起動したサーバーは、確認後に停止する。
- **停止したプロセスは、ユーザーに必ず報告する。**
- Windows のシステム、Docker・WSL 関連のプロセスは、スクリプトが自動停止せずエラーで止まる。回避せず、ユーザーに報告して指示を仰ぐ。
- DB（5432 番）の競合は対象外。データに影響し得るため、自動では停止せず、ユーザーに確認する。
- 機械的なガード：
  - `application.properties` の `server.port=8080`、`vite.config.ts` の `strictPort: true` により、使用中でも別ポートへ逃げず、エラーで止まる。
  - `.claude/hooks/guard-ports.sh` が、`--port`、`server.port`、`PORT=` など、別ポートを指定する起動コマンドをブロックする。
- ポート番号を変更する場合は、`application.properties`、`vite.config.ts`、`scripts/dev-servers.ps1`、このセクションを一緒に直す。

## 8. 開発環境のメモ
- DB は Docker の PostgreSQL（`docker compose up -d`、`github-study` フォルダで実行）。
- バックエンドは `backend/` で `./gradlew bootRun`（Spring Boot、Java 17。8080 番）。
- サーバーの起動・停止は「7. 開発サーバーのポート」のスクリプトを使う。
- **コードの検査（PR を作る前に、変更した側を必ず実行する）**
  - 画面：`frontend/` で `npm run check`（lint ＋ 型チェック）と `npm run build`。lint は**警告ゼロ**を保つ。
  - バックエンド：`backend/` で `./gradlew check`（テスト ＋ Checkstyle ＋ コンパイラの警告）。Checkstyle の**エラーは直す**。警告（複雑さなどの目安）は、増やさない。**テストには、Docker Desktop が動いている必要がある**（使い捨ての PostgreSQL コンテナを使う。開発用の DB は、止まっていてもよい）。
  - **CI（GitHub Actions、`.github/workflows/ci.yml`）**：PR を作ると、上の検査が自動で実行される。**PR を作ったら、CI の結果を確認し**（`gh pr checks <PR 番号>`）、不合格なら、原因（`gh run view --log-failed`）を直してから、マージを依頼する。CI が通っていない PR は、マージを依頼しない。
  - lint や Checkstyle の指摘を除外するときは、**理由をコメントで書く**（理由のない除外はしない）。
  - 設定の場所：`frontend/.oxlintrc.json`、`backend/config/checkstyle/checkstyle.xml`。実行方法と内容は [docs/09_品質レビュー.md](docs/09_品質レビュー.md) の「4. 自動チェックの導入」を参照。
  - 品質チェック（検査の実行、コードレビュー、ドキュメントと実装の食い違いの確認）の手順は、スキル `quality-check`（`.claude/skills/quality-check/SKILL.md`）に従う。実装を変えたら、ドキュメントを、実装を正として直す。
- フロントエンドは `frontend/`（Vite + React + TypeScript）。`npm install` のあと `npm run dev`（5173 番）。`/api` は Vite のプロキシでバックエンド（8080）へ転送される。`npm run build` と `npm run check` で確認できる。
- 画面の確認は、DB → API → 画面の順に起動し、`http://localhost:5173` を開く。動作の自動確認には、ヘッドレス Edge（`msedge.exe --headless=new --dump-dom <URL>`）が使える。
- `docker` / `gh` / `node` が PATH にない場合は、`C:\Program Files\Docker\Docker\resources\bin\docker.exe`、`C:\Program Files\GitHub CLI\gh.exe`、`C:\Program Files\nodejs\node.exe`（`npm.cmd` も同じフォルダ）を直接指定する。
