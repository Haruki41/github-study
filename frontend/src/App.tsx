import { useEffect, useState, type FormEvent } from 'react'

// API の応答の形（backend の TaskModels と対応）
type Card = { id: number; text: string }
type Column = { id: number; name: string; cards: Card[] }
type Board = { id: number; name: string; columns: Column[] }

type State =
  | { status: 'loading' }
  | { status: 'error'; message: string }
  | { status: 'ok'; board: Board }

// 入力が止まってから検索を送るまでの待ち時間（ミリ秒）
const SEARCH_DELAY_MS = 250

const EMPTY_TEXT_MESSAGE = 'タスクの内容を入力してください'

// ⑤ 入力欄・追加ボタン、⑥ エラー表示（F-02 カード追加）。列ごとに1つ置く。
function AddCardForm({ columnId, onAdded }: { columnId: number; onAdded: () => void }) {
  const [text, setText] = useState('')
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)

  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    if (submitting) return
    // 空欄・空白のみは追加しない
    if (text.trim() === '') {
      setError(EMPTY_TEXT_MESSAGE)
      return
    }
    setSubmitting(true)
    try {
      const res = await fetch('/api/cards', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ columnId, text }),
      })
      if (!res.ok) throw new Error(`HTTP ${res.status}`)
      setText('')
      setError(null)
      onAdded()
    } catch (err: unknown) {
      setError(`追加できませんでした（${err instanceof Error ? err.message : String(err)}）`)
    } finally {
      setSubmitting(false)
    }
  }

  return (
    <form className="add-form" onSubmit={handleSubmit} noValidate>
      <input
        type="text"
        className={error ? 'add-input invalid' : 'add-input'}
        placeholder="タスクを入力"
        aria-label="タスクの内容"
        aria-invalid={error !== null}
        value={text}
        onChange={(e) => {
          setText(e.target.value)
          setError(null) // 入力し始めたらエラー表示を消す
        }}
      />
      <button type="submit" className="add-button" disabled={submitting}>
        追加
      </button>
      {error && (
        <p className="field-error" role="alert">
          {error}
        </p>
      )}
    </form>
  )
}

// S-01 タスク管理ボード画面（F-01 ボード表示、F-02 カード追加、F-09 カード検索）。
function App() {
  const [state, setState] = useState<State>({ status: 'loading' })
  const [keyword, setKeyword] = useState('')
  // カードを追加したら増やして、ボードを取得し直す
  const [reloadCount, setReloadCount] = useState(0)

  useEffect(() => {
    const controller = new AbortController()
    const timer = window.setTimeout(() => {
      const q = keyword.trim()
      const url = q === '' ? '/api/board' : `/api/board?q=${encodeURIComponent(q)}`
      fetch(url, { signal: controller.signal })
        .then((res) => {
          if (!res.ok) throw new Error(`HTTP ${res.status}`)
          return res.json() as Promise<Board>
        })
        .then((board) => setState({ status: 'ok', board }))
        .catch((e: unknown) => {
          if (controller.signal.aborted) return
          setState({ status: 'error', message: e instanceof Error ? e.message : String(e) })
        })
    }, keyword === '' ? 0 : SEARCH_DELAY_MS)
    return () => {
      window.clearTimeout(timer)
      controller.abort()
    }
  }, [keyword, reloadCount])

  const isSearching = keyword.trim() !== ''
  const hasNoResult =
    state.status === 'ok' && state.board.columns.every((column) => column.cards.length === 0)

  return (
    <main className="app">
      <h1>タスク管理ボード</h1>
      <input
        type="search"
        className="search"
        placeholder="タスクを検索"
        aria-label="タスクを検索"
        value={keyword}
        onChange={(e) => setKeyword(e.target.value)}
      />
      {state.status === 'loading' && <p className="notice">読み込み中…</p>}
      {state.status === 'error' && (
        <p className="notice error">サーバーに接続できません（{state.message}）</p>
      )}
      {state.status === 'ok' && isSearching && hasNoResult && (
        <p className="notice">該当するタスクがありません</p>
      )}
      {state.status === 'ok' && (
        <div className="board">
          {state.board.columns.map((column) => (
            <section key={column.id} className="column">
              <h2>{column.name}</h2>
              <ul className="cards">
                {column.cards.map((card) => (
                  <li key={card.id} className="card">
                    {card.text}
                  </li>
                ))}
              </ul>
              <AddCardForm columnId={column.id} onAdded={() => setReloadCount((n) => n + 1)} />
            </section>
          ))}
        </div>
      )}
    </main>
  )
}

export default App
