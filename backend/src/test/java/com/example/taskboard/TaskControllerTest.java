package com.example.taskboard;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Transactional;

import com.example.taskboard.TaskModels.Card;
import com.example.taskboard.TaskModels.Column;
import com.jayway.jsonpath.JsonPath;

/**
 * API（HTTP）の約束を確かめる。URL、状態コード、返す JSON、エラーのときに何も変えないこと。
 * テスト用の DB（PostgreSQL のコンテナ）につなぐ。@Transactional により、テストが終わるとデータは元に戻る。
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@Transactional
class TaskControllerTest {

	@Autowired
	private MockMvc mvc;

	@Autowired
	private TaskRepository repository;

	/** 列（未着手・進行中・完了）の id を、左から順に返す。 */
	private List<Long> columnIds() {
		return repository.findBoard().orElseThrow().columns().stream().map(Column::id).toList();
	}

	private ResultActions send(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
			String json) throws Exception {
		return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(json));
	}

	/** POST /api/cards で、カードを追加し、作られたカードの id を返す。 */
	private long addCard(long columnId, String text) throws Exception {
		String body = send(post("/api/cards"), "{\"columnId\":" + columnId + ",\"text\":\"" + text + "\"}")
				.andExpect(status().isCreated()).andReturn().getResponse().getContentAsString();
		return ((Number) JsonPath.read(body, "$.id")).longValue();
	}

	/** 列のカードの文言を、表示順に返す（DB から読み直す）。 */
	private List<String> textsOf(long columnId) {
		return repository.findBoard().orElseThrow().columns().stream()
				.filter(c -> c.id() == columnId).findFirst().orElseThrow()
				.cards().stream().map(Card::text).toList();
	}

	// ---- GET /api/board ----

	@Test
	void boardHasThreeColumnsInOrder() throws Exception {
		mvc.perform(get("/api/board"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.columns.length()").value(3))
				.andExpect(jsonPath("$.columns[0].name").value("未着手"))
				.andExpect(jsonPath("$.columns[1].name").value("進行中"))
				.andExpect(jsonPath("$.columns[2].name").value("完了"));
	}

	@Test
	void boardSearchFiltersCardsButKeepsAllColumns() throws Exception {
		long todo = columnIds().get(0);
		long done = columnIds().get(2);
		addCard(todo, "Docker入門");
		addCard(done, "買い物に行く");

		mvc.perform(get("/api/board").param("q", "docker"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.columns.length()").value(3))
				.andExpect(jsonPath("$.columns[0].cards.length()").value(1))
				.andExpect(jsonPath("$.columns[0].cards[0].text").value("Docker入門"))
				.andExpect(jsonPath("$.columns[2].cards.length()").value(0));
		mvc.perform(get("/api/board").param("q", "zzz"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.columns.length()").value(3))
				.andExpect(jsonPath("$.columns[0].cards.length()").value(0));
	}

	@Test
	void boardSearchTreatsPercentAndUnderscoreAsPlainText() throws Exception {
		long todo = columnIds().get(0);
		addCard(todo, "50%達成");
		addCard(todo, "abc");

		mvc.perform(get("/api/board").param("q", "%"))
				.andExpect(jsonPath("$.columns[0].cards.length()").value(1))
				.andExpect(jsonPath("$.columns[0].cards[0].text").value("50%達成"));
	}

	// ---- GET /api/cards ----

	@Test
	void cardsCanBeListedAndFilteredByColumn() throws Exception {
		long todo = columnIds().get(0);
		long doing = columnIds().get(1);
		addCard(todo, "A");
		addCard(doing, "B");

		mvc.perform(get("/api/cards").param("columnId", String.valueOf(doing)))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.length()").value(1))
				.andExpect(jsonPath("$[0].text").value("B"));
		mvc.perform(get("/api/cards"))
				.andExpect(jsonPath("$.length()").value(2));
	}

	@Test
	void singleCardIsReturnedOr404() throws Exception {
		long id = addCard(columnIds().get(0), "一件");

		mvc.perform(get("/api/cards/" + id))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.text").value("一件"));
		mvc.perform(get("/api/cards/-1")).andExpect(status().isNotFound());
	}

	// ---- POST /api/cards ----

	@Test
	void postAddsToTheEndAndReturns201WithTheCard() throws Exception {
		long todo = columnIds().get(0);

		send(post("/api/cards"), "{\"columnId\":" + todo + ",\"text\":\"  最初  \"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.text").value("最初"))
				.andExpect(jsonPath("$.columnId").value(todo))
				.andExpect(jsonPath("$.position").value(0));
		send(post("/api/cards"), "{\"columnId\":" + todo + ",\"text\":\"次\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.position").value(1));
		assertEquals(List.of("最初", "次"), textsOf(todo));
	}

	@Test
	void postKeepsMarkupAsPlainText() throws Exception {
		long todo = columnIds().get(0);

		send(post("/api/cards"), "{\"columnId\":" + todo + ",\"text\":\"<script>alert(1)</script>\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.text").value("<script>alert(1)</script>"));
	}

	@Test
	void postRejectsInvalidRequestsWith400AndAddsNothing() throws Exception {
		long todo = columnIds().get(0);

		send(post("/api/cards"), "{\"columnId\":" + todo + ",\"text\":\"   \"}").andExpect(status().isBadRequest());
		send(post("/api/cards"), "{\"columnId\":" + todo + "}").andExpect(status().isBadRequest());
		send(post("/api/cards"), "{\"text\":\"列なし\"}").andExpect(status().isBadRequest());
		send(post("/api/cards"), "{\"columnId\":-1,\"text\":\"存在しない列\"}").andExpect(status().isBadRequest());
		send(post("/api/cards"), "これはJSONではない").andExpect(status().isBadRequest());
		assertEquals(List.of(), textsOf(todo));
	}

	@Test
	void postAcceptsExactly200CharactersAndRejects201() throws Exception {
		long todo = columnIds().get(0);
		String max = "あ".repeat(TaskModels.MAX_TEXT_LENGTH);

		send(post("/api/cards"), "{\"columnId\":" + todo + ",\"text\":\"" + max + "\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.text").value(max));
		send(post("/api/cards"), "{\"columnId\":" + todo + ",\"text\":\"" + max + "あ\"}")
				.andExpect(status().isBadRequest());
		assertEquals(List.of(max), textsOf(todo));
	}

	@Test
	void postTreatsFullWidthSpacesAsBlankAndStripsThemAtTheEnds() throws Exception {
		long todo = columnIds().get(0);

		send(post("/api/cards"), "{\"columnId\":" + todo + ",\"text\":\"　　\"}")
				.andExpect(status().isBadRequest());
		send(post("/api/cards"), "{\"columnId\":" + todo + ",\"text\":\"　前後　\"}")
				.andExpect(status().isCreated())
				.andExpect(jsonPath("$.text").value("前後"));
	}

	@Test
	void validationErrorsAreReturnedAsProblemDetailWithTheReason() throws Exception {
		send(post("/api/cards"), "{\"columnId\":" + columnIds().get(0) + ",\"text\":\"   \"}")
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.status").value(400))
				.andExpect(jsonPath("$.title").value("入力が正しくありません"))
				.andExpect(jsonPath("$.detail").value(org.hamcrest.Matchers.containsString("タスクの内容を入力してください")));
		mvc.perform(get("/api/cards/-1"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.status").value(404));
	}

	// ---- PATCH /api/cards/{id} ----

	@Test
	void patchChangesOnlyTheText() throws Exception {
		long todo = columnIds().get(0);
		long id = addCard(todo, "変更前");

		send(patch("/api/cards/" + id), "{\"text\":\"  変更後  \"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.text").value("変更後"))
				.andExpect(jsonPath("$.columnId").value(todo));
		assertEquals(List.of("変更後"), textsOf(todo));
	}

	@Test
	void patchMovesToTheEndOfAnotherColumn() throws Exception {
		long todo = columnIds().get(0);
		long doing = columnIds().get(1);
		long id = addCard(todo, "動かす");
		addCard(doing, "先客");

		send(patch("/api/cards/" + id), "{\"columnId\":" + doing + "}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.columnId").value(doing))
				.andExpect(jsonPath("$.position").value(1));
		assertEquals(List.of("先客", "動かす"), textsOf(doing));
		assertEquals(List.of(), textsOf(todo));
	}

	@Test
	void patchWithPositionInsertsAtThatPositionInAnotherColumn() throws Exception {
		long todo = columnIds().get(0);
		long doing = columnIds().get(1);
		long id = addCard(todo, "差し込む");
		addCard(doing, "A");
		addCard(doing, "B");

		send(patch("/api/cards/" + id), "{\"columnId\":" + doing + ",\"position\":1}").andExpect(status().isOk());

		assertEquals(List.of("A", "差し込む", "B"), textsOf(doing));
	}

	@Test
	void patchWithPositionReordersWithinTheSameColumn() throws Exception {
		long todo = columnIds().get(0);
		addCard(todo, "A");
		addCard(todo, "B");
		long c = addCard(todo, "C");

		send(patch("/api/cards/" + c), "{\"position\":0}").andExpect(status().isOk());
		assertEquals(List.of("C", "A", "B"), textsOf(todo));

		send(patch("/api/cards/" + c), "{\"position\":999}").andExpect(status().isOk())
				.andExpect(jsonPath("$.position").value(2));
		assertEquals(List.of("A", "B", "C"), textsOf(todo));
	}

	@Test
	void patchCanMoveAndChangeTextAtOnce() throws Exception {
		long todo = columnIds().get(0);
		long doing = columnIds().get(1);
		long id = addCard(todo, "前");

		send(patch("/api/cards/" + id), "{\"columnId\":" + doing + ",\"position\":0,\"text\":\"後\"}")
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.text").value("後"))
				.andExpect(jsonPath("$.columnId").value(doing));
	}

	@Test
	void patchToTheSameColumnWithoutPositionChangesNothing() throws Exception {
		long todo = columnIds().get(0);
		long id = addCard(todo, "そのまま");
		addCard(todo, "次");

		send(patch("/api/cards/" + id), "{\"columnId\":" + todo + "}").andExpect(status().isOk());

		assertEquals(List.of("そのまま", "次"), textsOf(todo));
	}

	@Test
	void patchRejectsInvalidRequestsWith400AndChangesNothing() throws Exception {
		long todo = columnIds().get(0);
		long id = addCard(todo, "守る");

		send(patch("/api/cards/" + id), "{}").andExpect(status().isBadRequest());
		send(patch("/api/cards/" + id), "{\"text\":\"   \"}").andExpect(status().isBadRequest());
		send(patch("/api/cards/" + id), "{\"position\":-1}").andExpect(status().isBadRequest());
		send(patch("/api/cards/" + id), "{\"columnId\":-1,\"text\":\"反映されない\"}").andExpect(status().isBadRequest());
		send(patch("/api/cards/" + id), "{\"columnId\":-1,\"position\":0}").andExpect(status().isBadRequest());
		send(patch("/api/cards/" + id), "これはJSONではない").andExpect(status().isBadRequest());
		assertEquals(List.of("守る"), textsOf(todo));
	}

	@Test
	void patchAcceptsExactly200CharactersAndRejects201() throws Exception {
		long todo = columnIds().get(0);
		long id = addCard(todo, "変更前");
		String max = "い".repeat(TaskModels.MAX_TEXT_LENGTH);

		send(patch("/api/cards/" + id), "{\"text\":\"" + max + "\"}").andExpect(status().isOk());
		send(patch("/api/cards/" + id), "{\"text\":\"" + max + "い\"}").andExpect(status().isBadRequest());
		assertEquals(List.of(max), textsOf(todo));
	}

	@Test
	void patchRejectsTextOfOnlyFullWidthSpaces() throws Exception {
		long todo = columnIds().get(0);
		long id = addCard(todo, "守る");

		send(patch("/api/cards/" + id), "{\"text\":\"　\"}").andExpect(status().isBadRequest());
		assertEquals(List.of("守る"), textsOf(todo));
	}

	@Test
	void patchOfAnUnknownCardIs404() throws Exception {
		send(patch("/api/cards/-1"), "{\"text\":\"x\"}").andExpect(status().isNotFound());
	}

	// ---- DELETE /api/cards/{id} ----

	@Test
	void deleteRemovesOnlyThatCardAndReturns204() throws Exception {
		long todo = columnIds().get(0);
		long remove = addCard(todo, "消す");
		addCard(todo, "残す");

		mvc.perform(delete("/api/cards/" + remove)).andExpect(status().isNoContent());

		assertEquals(List.of("残す"), textsOf(todo));
		mvc.perform(get("/api/cards/" + remove)).andExpect(status().isNotFound());
	}

	@Test
	void deleteOfAnUnknownOrAlreadyDeletedCardIs404() throws Exception {
		long id = addCard(columnIds().get(0), "一度だけ");

		mvc.perform(delete("/api/cards/" + id)).andExpect(status().isNoContent());
		mvc.perform(delete("/api/cards/" + id)).andExpect(status().isNotFound());
		mvc.perform(delete("/api/cards/-1")).andExpect(status().isNotFound());
	}
}
