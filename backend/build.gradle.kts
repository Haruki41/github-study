plugins {
	java
	checkstyle
	id("org.springframework.boot") version "4.0.9"
	id("io.spring.dependency-management") version "1.1.7"
}

group = "com.example"
version = "0.0.1-SNAPSHOT"

java {
	toolchain {
		languageVersion = JavaLanguageVersion.of(17)
	}
}

repositories {
	mavenCentral()
}

dependencies {
	implementation("org.springframework.boot:spring-boot-starter-webmvc")
	implementation("org.springframework.boot:spring-boot-starter-jdbc")
	// 入力の検証（Bean Validation：@Valid、@NotBlank、@Size など）
	implementation("org.springframework.boot:spring-boot-starter-validation")
	runtimeOnly("org.postgresql:postgresql")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testImplementation("org.springframework.boot:spring-boot-starter-validation-test")
	testImplementation("org.springframework.boot:spring-boot-starter-jdbc-test")
	// テスト用の DB を、使い捨ての PostgreSQL コンテナ（Docker）にする。開発用の DB（localhost:5432）には、つながない
	testImplementation("org.springframework.boot:spring-boot-testcontainers")
	testImplementation("org.testcontainers:testcontainers-junit-jupiter")
	testImplementation("org.testcontainers:testcontainers-postgresql")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
	useJUnitPlatform()
	// テストの JVM の文字コードを UTF-8 に固定する（日本語の文言を扱うため。環境の既定に左右されないようにする）
	jvmArgs("-Dfile.encoding=UTF-8")
}

// ソースコードの文字コードを UTF-8 に固定する（日本語の文字列・コメントがあるため）
tasks.withType<JavaCompile>().configureEach {
	options.encoding = "UTF-8"
}

// 静的検査（Checkstyle）。設定は config/checkstyle/checkstyle.xml。
// エラーはビルドを失敗させ、警告（複雑さなどの目安）は失敗させずに一覧へ出す。
// 実行：./gradlew checkstyleMain checkstyleTest（./gradlew check は、テストも含めて実行する）
checkstyle {
	toolVersion = "10.24.0"
	configFile = file("config/checkstyle/checkstyle.xml")
	maxWarnings = Int.MAX_VALUE
}

// コンパイラの警告をすべて有効にし、警告が出たらビルドを失敗させる。
tasks.withType<JavaCompile>().configureEach {
	options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
}
