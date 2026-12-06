package com.example.taskboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
	void addCardToUnknownColumnReturnsEmpty() {
		Optional<Card> added = repository.addCard(-1L, "どこにも入らない");

		assertTrue(added.isEmpty());
	}
}
