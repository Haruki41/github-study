package com.example.taskboard;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import com.example.taskboard.TaskModels.Board;
import com.example.taskboard.TaskModels.Card;
import com.example.taskboard.TaskModels.Column;

/** DB（PostgreSQL）から読み取る。値は必ず「?」のパラメータで渡す（SQL インジェクション対策）。 */
@Repository
public class TaskRepository {

	private static final RowMapper<Card> CARD_MAPPER = TaskRepository::mapCard;

	private final JdbcTemplate jdbc;

	public TaskRepository(JdbcTemplate jdbc) {
		this.jdbc = jdbc;
	}

	private static Card mapCard(ResultSet rs, int rowNum) throws SQLException {
		return new Card(
				rs.getLong("id"),
				rs.getLong("column_id"),
				rs.getString("text"),
				rs.getInt("position"),
				rs.getObject("created_at", OffsetDateTime.class));
	}

	/** 最初のボードを、列とカードごとまとめて取得する。ボードが無ければ空。 */
	public Optional<Board> findBoard() {
		return findBoard(null);
	}

	/** keyword が空でなければ、カード本文に含むカードだけを返す（列は常にすべて返す）。 */
	public Optional<Board> findBoard(String keyword) {
		List<Board> boards = jdbc.query(
				"SELECT id, name, created_at FROM boards ORDER BY id LIMIT 1",
				(rs, n) -> new Board(rs.getLong("id"), rs.getString("name"),
						rs.getObject("created_at", OffsetDateTime.class), List.of()));
		if (boards.isEmpty()) {
			return Optional.empty();
		}
		Board board = boards.get(0);

		StringBuilder cardSql = new StringBuilder("""
				SELECT ca.id, ca.column_id, ca.text, ca.position, ca.created_at
				FROM cards ca JOIN columns co ON co.id = ca.column_id
				WHERE co.board_id = ?
				""");
		List<Object> cardParams = new ArrayList<>();
		cardParams.add(board.id());
		if (keyword != null && !keyword.isBlank()) {
			// position() を使い、% や _ を含む検索語もそのまま文字として扱う
			cardSql.append(" AND position(lower(?) in lower(ca.text)) > 0");
			cardParams.add(keyword.trim());
		}
		cardSql.append(" ORDER BY ca.position, ca.id");
		List<Card> cards = jdbc.query(cardSql.toString(), CARD_MAPPER, cardParams.toArray());
		Map<Long, List<Card>> cardsByColumn = new LinkedHashMap<>();
		for (Card card : cards) {
			cardsByColumn.computeIfAbsent(card.columnId(), k -> new ArrayList<>()).add(card);
		}

		List<Column> columns = jdbc.query(
				"SELECT id, name, position FROM columns WHERE board_id = ? ORDER BY position, id",
				(rs, n) -> new Column(rs.getLong("id"), rs.getString("name"), rs.getInt("position"),
						cardsByColumn.getOrDefault(rs.getLong("id"), List.of())),
				board.id());

		return Optional.of(new Board(board.id(), board.name(), board.createdAt(), columns));
	}

	/** カード一覧。columnId・keyword は省略可（null なら絞り込まない）。 */
	public List<Card> findCards(Long columnId, String keyword) {
		StringBuilder sql = new StringBuilder(
				"SELECT id, column_id, text, position, created_at FROM cards WHERE 1 = 1");
		List<Object> params = new ArrayList<>();
		if (columnId != null) {
			sql.append(" AND column_id = ?");
			params.add(columnId);
		}
		if (keyword != null && !keyword.isBlank()) {
			// position() を使い、% や _ を含む検索語もそのまま文字として扱う
			sql.append(" AND position(lower(?) in lower(text)) > 0");
			params.add(keyword.trim());
		}
		sql.append(" ORDER BY column_id, position, id");
		return jdbc.query(sql.toString(), CARD_MAPPER, params.toArray());
	}

	/**
	 * 指定した列の末尾にカードを追加し、作成したカードを返す。列が無ければ空。
	 * 列の存在確認・末尾の位置の計算・追加を、1つの SQL でまとめて行う。
	 */
	public Optional<Card> addCard(long columnId, String text) {
		return jdbc.query(
				"""
				INSERT INTO cards (column_id, text, position)
				SELECT co.id, ?, COALESCE((SELECT MAX(ca.position) + 1 FROM cards ca WHERE ca.column_id = co.id), 0)
				FROM columns co WHERE co.id = ?
				RETURNING id, column_id, text, position, created_at
				""", CARD_MAPPER, text, columnId).stream().findFirst();
	}

	/**
	 * カードを別の列の末尾へ移動し、更新後のカードを返す。カードまたは移動先の列が無ければ空。
	 * 列の存在確認・末尾の位置の計算・更新を、1つの SQL でまとめて行う。
	 */
	public Optional<Card> moveCard(long id, long columnId) {
		return jdbc.query(
				"""
				UPDATE cards SET column_id = co.id,
				       position = COALESCE((SELECT MAX(ca.position) + 1 FROM cards ca WHERE ca.column_id = co.id), 0)
				FROM columns co
				WHERE cards.id = ? AND co.id = ?
				RETURNING cards.id, cards.column_id, cards.text, cards.position, cards.created_at
				""", CARD_MAPPER, id, columnId).stream().findFirst();
	}

	/**
	 * カードを、指定した列の position 番目（0 始まり）に入れ、更新後のカードを返す。
	 * 同じ列を指定すれば、その列の中での並べ替えになる。カードまたは列が無ければ空。
	 * position が範囲外のときは、先頭か末尾に丸める。入れた列（と、元の列）の position は、0 から振り直す。
	 */
	@Transactional
	public Optional<Card> placeCard(long id, long columnId, int position) {
		Optional<Card> current = findCard(id);
		if (current.isEmpty()) {
			return Optional.empty();
		}
		Integer columnCount = jdbc.queryForObject("SELECT count(*) FROM columns WHERE id = ?", Integer.class, columnId);
		if (columnCount == null || columnCount == 0) {
			return Optional.empty();
		}
		long fromColumnId = current.get().columnId();

		// 入れる列の、動かすカード以外の並び順に、動かすカードを差し込む
		List<Long> ids = new ArrayList<>(jdbc.queryForList(
				"SELECT id FROM cards WHERE column_id = ? AND id <> ? ORDER BY position, id", Long.class, columnId, id));
		ids.add(Math.max(0, Math.min(position, ids.size())), id);

		jdbc.update("UPDATE cards SET column_id = ? WHERE id = ?", columnId, id);
		renumber(ids);
		if (fromColumnId != columnId) {
			renumber(jdbc.queryForList(
					"SELECT id FROM cards WHERE column_id = ? ORDER BY position, id", Long.class, fromColumnId));
		}
		return findCard(id);
	}

	/** ids の並び順どおりに、position を 0 から振り直す。 */
	private void renumber(List<Long> ids) {
		List<Object[]> params = new ArrayList<>();
		for (int i = 0; i < ids.size(); i++) {
			params.add(new Object[] { i, ids.get(i) });
		}
		jdbc.batchUpdate("UPDATE cards SET position = ? WHERE id = ?", params);
	}

	/** カードの文言を変更し、更新後のカードを返す。カードが無ければ空。 */
	public Optional<Card> updateText(long id, String text) {
		return jdbc.query(
				"""
				UPDATE cards SET text = ? WHERE id = ?
				RETURNING id, column_id, text, position, created_at
				""", CARD_MAPPER, text, id).stream().findFirst();
	}

	/** カードを削除する。削除できたら true、そのカードが無ければ false。 */
	public boolean deleteCard(long id) {
		return jdbc.update("DELETE FROM cards WHERE id = ?", id) > 0;
	}

	public Optional<Card> findCard(long id) {
		return jdbc.query(
				"SELECT id, column_id, text, position, created_at FROM cards WHERE id = ?",
				CARD_MAPPER, id).stream().findFirst();
	}
}
