package com.example.taskboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.transaction.annotation.Transactional;

import com.example.taskboard.TaskModels.Board;
import com.example.taskboard.TaskModels.Card;
import com.example.taskboard.TaskModels.Column;

/** テスト用の DB（PostgreSQL のコンテナ）に接続して試す。@Transactional により、テストが終わるとデータは元に戻る。 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
@Transactional
class TaskRepositoryTest {

	@Autowired
	private TaskRepository repository;

	private Column firstColumn() {
		Board board = repository.findBoard().orElseThrow();
		return board.columns().get(0);
	}

	@Test
	void addCardAppendsToTheEndOfTheColumn() {
		Column column = firstColumn();
		int maxPosition = column.cards().stream().mapToInt(Card::position).max().orElse(-1);

		Card added = repository.addCard(column.id(), "追加テスト").orElseThrow();

		assertEquals(column.id(), added.columnId());
		assertEquals("追加テスト", added.text());
		assertEquals(maxPosition + 1, added.position());
		assertTrue(repository.findCard(added.id()).isPresent());
	}

	@Test
	void addCardKeepsMarkupAsPlainText() {
		Card added = repository.addCard(firstColumn().id(), "<script>alert(1)</script> ' % _").orElseThrow();

		assertEquals("<script>alert(1)</script> ' % _", repository.findCard(added.id()).orElseThrow().text());
	}

	@Test
	void moveCardGoesToTheEndOfTheTargetColumn() {
		Board board = repository.findBoard().orElseThrow();
		Column from = board.columns().get(0);
		Column to = board.columns().get(1);
		int maxPosition = to.cards().stream().mapToInt(Card::position).max().orElse(-1);
		Card card = repository.addCard(from.id(), "移動テスト").orElseThrow();

		Card moved = repository.moveCard(card.id(), to.id()).orElseThrow();

		assertEquals(card.id(), moved.id());
		assertEquals(to.id(), moved.columnId());
		assertEquals("移動テスト", moved.text());
		assertEquals(maxPosition + 1, moved.position());
		assertEquals(to.id(), repository.findCard(card.id()).orElseThrow().columnId());
	}

	@Test
	void moveCardToUnknownColumnKeepsTheCardWhereItIs() {
		Column column = firstColumn();
		Card card = repository.addCard(column.id(), "動かさない").orElseThrow();

		assertTrue(repository.moveCard(card.id(), -1L).isEmpty());
		assertEquals(column.id(), repository.findCard(card.id()).orElseThrow().columnId());
	}

	@Test
	void moveUnknownCardReturnsEmpty() {
		assertTrue(repository.moveCard(-1L, firstColumn().id()).isEmpty());
	}

	/** 列のカードを、表示順（position、id）に取り出す。 */
	private List<Card> cardsOf(long columnId) {
		return repository.findBoard().orElseThrow().columns().stream()
				.filter(c -> c.id() == columnId).findFirst().orElseThrow().cards();
	}

	private List<Long> idsOf(long columnId) {
		return cardsOf(columnId).stream().map(Card::id).toList();
	}

	/** position が 0, 1, 2, ... と連続していること。 */
	private void assertConsecutive(long columnId) {
		List<Card> cards = cardsOf(columnId);
		for (int i = 0; i < cards.size(); i++) {
			assertEquals(i, cards.get(i).position());
		}
	}

	@Test
	void placeCardReordersWithinTheSameColumn() {
		Column column = firstColumn();
		repository.addCard(column.id(), "並べ替え1");
		repository.addCard(column.id(), "並べ替え2");
		List<Long> before = idsOf(column.id());
		long first = before.get(0);

		// 先頭のカードを、末尾へ（範囲外の値は末尾に丸める）
		repository.placeCard(first, column.id(), 999).orElseThrow();

		List<Long> expected = new ArrayList<>(before.subList(1, before.size()));
		expected.add(first);
		assertEquals(expected, idsOf(column.id()));
		assertConsecutive(column.id());

		// 末尾のカードを、先頭へ
		repository.placeCard(first, column.id(), 0).orElseThrow();
		assertEquals(before, idsOf(column.id()));
		assertConsecutive(column.id());
	}

	@Test
	void placeCardIntoAnotherColumnAtTheGivenPosition() {
		Board board = repository.findBoard().orElseThrow();
		Column from = board.columns().get(0);
		Column to = board.columns().get(1);
		Card moving = repository.addCard(from.id(), "差し込み").orElseThrow();
		List<Long> toBefore = idsOf(to.id());
		int middle = Math.min(1, toBefore.size());

		Card placed = repository.placeCard(moving.id(), to.id(), middle).orElseThrow();

		assertEquals(to.id(), placed.columnId());
		assertEquals(middle, placed.position());
		List<Long> expected = new ArrayList<>(toBefore);
		expected.add(middle, moving.id());
		assertEquals(expected, idsOf(to.id()));
		assertTrue(!idsOf(from.id()).contains(moving.id()));
		assertConsecutive(to.id());
		assertConsecutive(from.id());
	}

	@Test
	void placeCardAtFrontOfAnotherColumn() {
		Board board = repository.findBoard().orElseThrow();
		Column from = board.columns().get(0);
		Column to = board.columns().get(2);
		Card moving = repository.addCard(from.id(), "先頭へ").orElseThrow();
		List<Long> toBefore = idsOf(to.id());

		repository.placeCard(moving.id(), to.id(), 0).orElseThrow();

		List<Long> expected = new ArrayList<>(toBefore);
		expected.add(0, moving.id());
		assertEquals(expected, idsOf(to.id()));
		assertConsecutive(to.id());
	}

	@Test
	void placeCardToUnknownColumnOrOfUnknownCardReturnsEmpty() {
		Column column = firstColumn();
		Card card = repository.addCard(column.id(), "動かさない2").orElseThrow();
		List<Long> before = idsOf(column.id());

		assertTrue(repository.placeCard(card.id(), -1L, 0).isEmpty());
		assertTrue(repository.placeCard(-1L, column.id(), 0).isEmpty());
		assertEquals(before, idsOf(column.id()));
	}

	@Test
	void updateTextChangesOnlyTheText() {
		Column column = firstColumn();
		Card card = repository.addCard(column.id(), "変更前").orElseThrow();

		Card updated = repository.updateText(card.id(), "変更後 <b>x</b> ' % _").orElseThrow();

		assertEquals(card.id(), updated.id());
		assertEquals("変更後 <b>x</b> ' % _", updated.text());
		assertEquals(card.columnId(), updated.columnId());
		assertEquals(card.position(), updated.position());
		assertEquals("変更後 <b>x</b> ' % _", repository.findCard(card.id()).orElseThrow().text());
	}

	@Test
	void updateTextOfUnknownCardReturnsEmpty() {
		assertTrue(repository.updateText(-1L, "どこにもない").isEmpty());
	}

	@Test
	void deleteCardRemovesOnlyThatCard() {
		Column column = firstColumn();
		Card keep = repository.addCard(column.id(), "残す").orElseThrow();
		Card remove = repository.addCard(column.id(), "消す").orElseThrow();

		assertTrue(repository.deleteCard(remove.id()));

		assertTrue(repository.findCard(remove.id()).isEmpty());
		assertTrue(repository.findCard(keep.id()).isPresent());
	}

	@Test
	void deleteUnknownCardReturnsFalse() {
		assertFalse(repository.deleteCard(-1L));
	}

	@Test
	void databaseRejectsTextLongerThanTheLimitEvenIfTheAppDoesNotCheck() {
		Column column = firstColumn();
		String tooLong = "あ".repeat(TaskModels.MAX_TEXT_LENGTH + 1);

		// アプリの検証（@Valid）を通さずに、リポジトリへ直接渡しても、DB の CHECK 制約が防ぐ
		assertThrows(DataIntegrityViolationException.class, () -> repository.addCard(column.id(), tooLong));
	}

	@Test
	void addCardToUnknownColumnReturnsEmpty() {
		Optional<Card> added = repository.addCard(-1L, "どこにも入らない");

		assertTrue(added.isEmpty());
	}
}
