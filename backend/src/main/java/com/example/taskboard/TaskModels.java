package com.example.taskboard;

import java.time.OffsetDateTime;
import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.PositiveOrZero;
import jakarta.validation.constraints.Size;

/** API が返す JSON の形と、受け取る JSON の形（入力の検証つき）。 */
public final class TaskModels {

	/** カードの文言の最大の長さ（文字数）。DB の CHECK（schema.sql の cards_text_length）と、画面の入力欄の maxLength と、そろえる。 */
	public static final int MAX_TEXT_LENGTH = 200;

	private static final String BLANK_MESSAGE = "タスクの内容を入力してください";
	private static final String TOO_LONG_MESSAGE = "タスクの内容は " + MAX_TEXT_LENGTH + " 文字以内で入力してください";

	private TaskModels() {
	}

	public record Card(long id, long columnId, String text, int position, OffsetDateTime createdAt) {
	}

	/** カード追加（POST /api/cards）のリクエスト本文。 */
	public record CreateCardRequest(
			@NotNull(message = "columnId は必須です") Long columnId,
			@NotBlank(message = BLANK_MESSAGE) @Size(max = MAX_TEXT_LENGTH, message = TOO_LONG_MESSAGE) String text) {
	}

	/**
	 * カード更新（PATCH /api/cards/{id}）のリクエスト本文。送った項目だけを変える。
	 * text は、省略できるが、送るなら、空白だけではいけない（(?sU) は、改行・全角空白も空白として扱う指定）。
	 */
	public record UpdateCardRequest(
			Long columnId,
			@Pattern(regexp = "(?sU).*\\S.*", message = BLANK_MESSAGE)
			@Size(max = MAX_TEXT_LENGTH, message = TOO_LONG_MESSAGE) String text,
			@PositiveOrZero(message = "position は 0 以上にしてください") Integer position) {
	}

	public record Column(long id, String name, int position, List<Card> cards) {
	}

	public record Board(long id, String name, OffsetDateTime createdAt, List<Column> columns) {
	}
}
