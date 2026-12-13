package com.example.taskboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

import com.example.taskboard.TaskModels.Board;
import com.example.taskboard.TaskModels.Card;
import com.example.taskboard.TaskModels.Column;

/** DB（PostgreSQL）に接続して試す。@Transactional により、テストが終わるとデータは元に戻る。 */
@SpringBootTest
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
	void addCardToUnknownColumnReturnsEmpty() {
		Optional<Card> added = repository.addCard(-1L, "どこにも入らない");

		assertTrue(added.isEmpty());
	}
}
