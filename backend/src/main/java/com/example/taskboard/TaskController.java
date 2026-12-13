package com.example.taskboard;

import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import com.example.taskboard.TaskModels.Board;
import com.example.taskboard.TaskModels.Card;
import com.example.taskboard.TaskModels.CreateCardRequest;
import com.example.taskboard.TaskModels.UpdateCardRequest;

/** タスク管理の API。読み取り（R）と、カードの追加（C）・移動（U）・削除（D）。 */
@RestController
@RequestMapping("/api")
public class TaskController {

	private final TaskRepository repository;

	public TaskController(TaskRepository repository) {
		this.repository = repository;
	}

	/** ボード・列・カードをまとめて取得する。?q=Docker で、カードだけをキーワードで絞り込む（列は常に3つ）。 */
	@GetMapping("/board")
	public Board board(@RequestParam(required = false) String q) {
		return repository.findBoard(q)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "ボードがありません"));
	}

	/** カード一覧。?columnId=1 で列、?q=Docker でキーワードの絞り込み。 */
	@GetMapping("/cards")
	public List<Card> cards(
			@RequestParam(required = false) Long columnId,
			@RequestParam(required = false) String q) {
		return repository.findCards(columnId, q);
	}

	/** カードを、指定した列の末尾に追加する（F-02）。本文が空・空白のみ、または列が無いときは 400。 */
	@PostMapping("/cards")
	@ResponseStatus(HttpStatus.CREATED)
	public Card addCard(@RequestBody CreateCardRequest request) {
		if (request.columnId() == null) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "columnId は必須です");
		}
		String text = request.text() == null ? "" : request.text().trim();
		if (text.isEmpty()) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "タスクの内容を入力してください");
		}
		return repository.addCard(request.columnId(), text)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
						"列が見つかりません: " + request.columnId()));
	}

	/**
	 * カードを更新する。送った項目だけを変える（columnId と text は、どちらも任意）。
	 * <ul>
	 * <li>columnId：別の列の末尾へ移動する（F-03）。今の列と同じなら何もしない（並べ替えは F-08）</li>
	 * <li>text：カードの文言を変更する（F-06）。前後の空白は除く</li>
	 * </ul>
	 * カードが無ければ 404。両方とも無い、text が空・空白のみ、列が無いときは 400（何も変更しない）。
	 */
	@PatchMapping("/cards/{id}")
	public Card updateCard(@PathVariable long id, @RequestBody UpdateCardRequest request) {
		Card card = repository.findCard(id)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "カードが見つかりません: " + id));
		if (request.columnId() == null && request.text() == null) {
			throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "columnId か text のどちらかは必須です");
		}
		String text = null;
		if (request.text() != null) {
			text = request.text().trim();
			if (text.isEmpty()) {
				throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "タスクの内容を入力してください");
			}
		}
		// 先に失敗し得る移動を行い、失敗したら何も変更しない
		if (request.columnId() != null && card.columnId() != request.columnId()) {
			card = repository.moveCard(id, request.columnId())
					.orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST,
							"列が見つかりません: " + request.columnId()));
		}
		if (text != null) {
			card = repository.updateText(id, text).orElse(card);
		}
		return card;
	}

	/** カードを削除する（F-04）。削除できたら 204、カードが無ければ 404。 */
	@DeleteMapping("/cards/{id}")
	@ResponseStatus(HttpStatus.NO_CONTENT)
	public void deleteCard(@PathVariable long id) {
		if (!repository.deleteCard(id)) {
			throw new ResponseStatusException(HttpStatus.NOT_FOUND, "カードが見つかりません: " + id);
		}
	}

	/** カードを1件取得する。無ければ 404。 */
	@GetMapping("/cards/{id}")
	public Card card(@PathVariable long id) {
		return repository.findCard(id)
				.orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "カードが見つかりません: " + id));
	}
}
