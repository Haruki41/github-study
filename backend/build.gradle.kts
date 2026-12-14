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
	runtimeOnly("org.postgresql:postgresql")
	testImplementation("org.springframework.boot:spring-boot-starter-webmvc-test")
	testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

tasks.withType<Test> {
	useJUnitPlatform()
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
