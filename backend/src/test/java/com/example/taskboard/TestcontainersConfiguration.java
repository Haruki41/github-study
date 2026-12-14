package com.example.taskboard;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.context.annotation.Bean;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

/**
 * テスト用の DB。使い捨ての PostgreSQL コンテナ（Docker）を起動し、アプリの接続先に自動で差し替える。
 * 開発用の DB（localhost:5432）には、つながない。実行には、Docker が動いている必要がある。
 * すべてのテストクラスが、この設定を読み込む（同じコンテナを、テスト全体で1つだけ使う）。
 */
@TestConfiguration(proxyBeanMethods = false)
public class TestcontainersConfiguration {

	/** 本番（docker-compose.yml）と同じバージョンの PostgreSQL を使う。 */
	private static final String POSTGRES_IMAGE = "postgres:17";

	@Bean
	@ServiceConnection
	PostgreSQLContainer postgresContainer() {
		return new PostgreSQLContainer(DockerImageName.parse(POSTGRES_IMAGE));
	}
}
