package com.example.taskboard;

import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;

/** アプリが、テスト用の DB につないで、起動できること。 */
@SpringBootTest
@Import(TestcontainersConfiguration.class)
class TaskboardApplicationTests {

	@Test
	void contextLoads() {
		// 起動できれば成功（失敗すると、ここに来る前に、例外で落ちる）
	}

}
