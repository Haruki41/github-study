import { useEffect, useRef, useState, type FormEvent } from 'react'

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

// カードの文言の最大の長さ（文字数）。サーバー（TaskModels.MAX_TEXT_LENGTH）と DB の制約と、そろえる
const MAX_TEXT_LENGTH = 200

// 文字数が上限に達したことを知らせる（入力欄の maxLength で、それ以上は入力できず、貼り付けも切られるため、気づけるようにする）
function LimitNotice({ length }: { length: number }) {
  if (length < MAX_TEXT_LENGTH) return null
  return (
    // <output> は、読み上げソフトに、結果の更新として伝わる（role="status" と同じ意味）
    <output className="field-hint">制限の {MAX_TEXT_LENGTH} 文字に達しました</output>
  )
}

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
        maxLength={MAX_TEXT_LENGTH}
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
      <LimitNotice length={text.length} />
      {error && (
        <p className="field-error" role="alert">
          {error}
        </p>
      )}
    </form>
  )
}

// カードの文言を書き換える入力欄（F-06 カード編集）。Enter か「保存」で保存、Esc か「キャンセル」で取り消す。
function EditCardForm({
  card,
  onSaved,
  onCancel,
}: {
  card: Card
  onSaved: () => void
  onCancel: () => void
}) {
  const [text, setText] = useState(card.text)
  const [error, setError] = useState<string | null>(null)
  const [submitting, setSubmitting] = useState(false)
  const inputRef = useRef<HTMLInputElement>(null)

  // 編集を始めた（この部品が表示された）ときだけ、入力欄にフォーカスする
  useEffect(() => {
    inputRef.current?.focus()
  }, [])

  async function handleSubmit(e: FormEvent) {
    e.preventDefault()
    if (submitting) return
    // 空欄・空白のみは保存しない
    if (text.trim() === '') {
      setError(EMPTY_TEXT_MESSAGE)
      return
    }
    // 変更がなければ、通信せずに編集を終える
    if (text.trim() === card.text) {
      onCancel()
      return
    }
    setSubmitting(true)
    try {
      const res = await fetch(`/api/cards/${card.id}`, {
        method: 'PATCH',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ text }),
      })
      if (!res.ok) throw new Error(`HTTP ${res.status}`)
      onSaved()
    } catch (err: unknown) {
      setError(`保存できませんでした（${err instanceof Error ? err.message : String(err)}）`)
      setSubmitting(false)
    }
  }

  return (
    <form className="edit-form" onSubmit={handleSubmit} noValidate>
      <input
        type="text"
        className={error ? 'add-input invalid' : 'add-input'}
        aria-label="タスクの内容を編集"
        maxLength={MAX_TEXT_LENGTH}
        aria-invalid={error !== null}
        ref={inputRef}
        value={text}
        onChange={(e) => {
          setText(e.target.value)
          setError(null) // 入力し始めたらエラー表示を消す
        }}
        onKeyDown={(e) => {
          if (e.key === 'Escape') onCancel()
        }}
      />
      <button type="submit" className="add-button" disabled={submitting}>
        保存
      </button>
      <button type="button" className="cancel-button" onClick={onCancel}>
        キャンセル
      </button>
      <LimitNotice length={text.length} />
      {error && (
        <p className="field-error" role="alert">
          {error}
        </p>
      )}
    </form>
  )
}

// ドラッグ中のカード（どの列から動かしているか）
type Dragging = { cardId: number; fromColumnId: number }

// S-01 タスク管理ボード画面（F-01 ボード表示、F-02 カード追加、F-03 カード移動、F-06 カード編集、F-09 カード検索）。
function App() {
  const [state, setState] = useState<State>({ status: 'loading' })
  const [keyword, setKeyword] = useState('')
  // カードを追加・移動したら増やして、ボードを取得し直す
  const [reloadCount, setReloadCount] = useState(0)
  const [dragging, setDragging] = useState<Dragging | null>(null)
  const [overColumnId, setOverColumnId] = useState<number | null>(null)
  // ドロップ先の列の中で、何番目に入れるか（0 始まり。検索中は決めない）
  const [overIndex, setOverIndex] = useState<number | null>(null)
  const [actionError, setActionError] = useState<string | null>(null)
  // 編集中のカード（同時に1枚だけ）
  const [editingId, setEditingId] = useState<number | null>(null)
  // 検索中は、見えていないカードがあるため、位置を指定した挿入・並べ替えはしない（列の末尾への移動だけ）
  const isSearching = keyword.trim() !== ''

  function endDrag() {
    setDragging(null)
    setOverColumnId(null)
    setOverIndex(null)
  }

  // 「×」が押されたら、確認なしでカードを削除する（F-04）
  async function handleDelete(cardId: number) {
    try {
      const res = await fetch(`/api/cards/${cardId}`, { method: 'DELETE' })
      if (!res.ok) throw new Error(`HTTP ${res.status}`)
      setActionError(null)
    } catch (err: unknown) {
      setActionError(`削除できませんでした（${err instanceof Error ? err.message : String(err)}）`)
    }
    setReloadCount((n) => n + 1)
  }

  // 列にドロップされたら、カードをその列の、ドロップした位置へ入れる（F-03、F-08）。
  // 同じ列なら並べ替え。位置が変わらないときは、何もしない。
  // 検索中は位置を決めないので、別の列なら末尾へ移動し、同じ列なら何もしない。
  async function handleDrop(column: Column) {
    const dropped = dragging
    const index = overColumnId === column.id ? overIndex : null
    endDrag()
    if (dropped === null) return
    const body: { columnId: number; position?: number } = { columnId: column.id }
    if (index !== null && !isSearching) {
      const fromIndex = column.cards.findIndex((c) => c.id === dropped.cardId) // 別の列からなら -1
      // サーバーの position は「動かすカードを除いた列」での番号なので、同じ列で下へ動かすときは 1 つ減らす
      const position = fromIndex !== -1 && fromIndex < index ? index - 1 : index
      if (position === fromIndex) return // 同じ場所
      body.position = position
    } else if (dropped.fromColumnId === column.id) {
      return
    }
    try {
      const res = await fetch(`/api/cards/${dropped.cardId}`, {
        method: 'PATCH',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify(body),
      })
      if (!res.ok) throw new Error(`HTTP ${res.status}`)
      setActionError(null)
    } catch (err: unknown) {
      setActionError(`移動できませんでした（${err instanceof Error ? err.message : String(err)}）`)
    }
    setReloadCount((n) => n + 1)
  }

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
    // reloadCount は、effect の中では読まないが、「取得し直して」という合図として、意図的に入れている。
    // oxlint-disable-next-line react/exhaustive-effect-dependencies -- 取得し直しの合図（品質レビュー M3 で、作りを見直す予定）
  }, [keyword, reloadCount])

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
      {actionError && <p className="notice error">{actionError}</p>}
      {state.status === 'ok' && (
        <div className="board">
          {state.board.columns.map((column) => (
            <section
              key={column.id}
              className={
                dragging !== null &&
                overColumnId === column.id &&
                dragging.fromColumnId !== column.id
                  ? 'column drop-target'
                  : 'column'
              }
              onDragOver={(e) => {
                if (dragging === null) return
                e.preventDefault() // これでドロップできる場所になる
                e.dataTransfer.dropEffect = 'move'
                setOverColumnId(column.id)
                // マウスより上にあるカード（中央より上のもの）の数が、入れる位置になる
                const cards = Array.from(e.currentTarget.querySelectorAll<HTMLElement>('li.card'))
                const index = cards.filter((el) => {
                  const rect = el.getBoundingClientRect()
                  return rect.top + rect.height / 2 < e.clientY
                }).length
                setOverIndex(isSearching ? null : index)
              }}
              onDragLeave={(e) => {
                // 列の中の子要素に移っただけのときは、強調表示を消さない
                if (!e.currentTarget.contains(e.relatedTarget as Node | null)) {
                  setOverColumnId((id) => (id === column.id ? null : id))
                  setOverIndex(null)
                }
              }}
              onDrop={(e) => {
                e.preventDefault()
                void handleDrop(column)
              }}
            >
              <h2>{column.name}</h2>
              <ul className="cards">
                {column.cards.map((card, cardIndex) =>
                  editingId === card.id ? (
                    // 編集中のカードは、ドラッグできない（draggable を付けない）
                    <li key={card.id} className="card editing">
                      <EditCardForm
                        card={card}
                        onSaved={() => {
                          setEditingId(null)
                          setActionError(null)
                          setReloadCount((n) => n + 1)
                        }}
                        onCancel={() => setEditingId(null)}
                      />
                    </li>
                  ) : (
                    // ドラッグ＆ドロップはマウス操作が前提で、キーボードでは動かせない（品質レビュー M5。PC のブラウザ前提）
                    // oxlint-disable-next-line jsx-a11y/no-noninteractive-element-interactions -- 同上
                    <li
                      key={card.id}
                      className={[
                        'card',
                        dragging?.cardId === card.id ? 'dragging' : '',
                        // 入れる位置を、カードの上（または、末尾なら最後のカードの下）の線で示す
                        dragging !== null && overColumnId === column.id && overIndex === cardIndex
                          ? 'drop-before'
                          : '',
                        dragging !== null &&
                        overColumnId === column.id &&
                        overIndex === column.cards.length &&
                        cardIndex === column.cards.length - 1
                          ? 'drop-after'
                          : '',
                      ]
                        .filter(Boolean)
                        .join(' ')}
                      draggable
                      onDragStart={(e) => {
                        e.dataTransfer.setData('text/plain', String(card.id))
                        e.dataTransfer.effectAllowed = 'move'
                        setDragging({ cardId: card.id, fromColumnId: column.id })
                      }}
                      onDragEnd={endDrag}
                    >
                      <span className="card-text" onDoubleClick={() => setEditingId(card.id)}>
                        {card.text}
                      </span>
                      <span className="card-buttons">
                        <button
                          type="button"
                          className="edit-button"
                          aria-label={`カード「${card.text}」を編集`}
                          onClick={() => setEditingId(card.id)}
                        >
                          ✎
                        </button>
                        <button
                          type="button"
                          className="delete-button"
                          aria-label={`カード「${card.text}」を削除`}
                          onClick={() => void handleDelete(card.id)}
                        >
                          ×
                        </button>
                      </span>
                    </li>
                  ),
                )}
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
