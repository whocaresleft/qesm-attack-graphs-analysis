package qesm.project;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import qesm.project.xml.TestResourceHelper;

public class MainTest {

	@Test
	public void testMainWithDefaultExamplesDirectoryAndNoGuiRunsComparison() {
		String output = runCapturingStdout(new String[] { "--no-gui" });

		assertThat(output).contains("=== QESM Attack Graph Strategy Comparison ===", "SCADA - Insider (Advise Baseline)");
		assertThat(output).doesNotContain(
			"SCADA - External Nation-State",
			"SCADA - Disgruntled Admin",
			"Cloud Production - EDR Stealth Breach"
		);
	}

	@Test
	public void testMainWithCustomDirectoryAndNoGuiRunsComparison(@TempDir Path tempDir) throws IOException {
		Files.copy(
			TestResourceHelper.resource("/xml/scenario/map/", "sampleGraph.xml"),
			tempDir.resolve("sampleGraph.xml")
		);

		String output = runCapturingStdout(new String[] { tempDir.toString(), "--no-gui" });

		assertThat(output).contains(
			"=== QESM Attack Graph Strategy Comparison ===",
			tempDir.toAbsolutePath().normalize().toString()
		);
	}

	private static String runCapturingStdout(String[] args) {
		PrintStream originalOut = System.out;
		ByteArrayOutputStream buffer = new ByteArrayOutputStream();
		try (PrintStream captured = new PrintStream(buffer, true, StandardCharsets.UTF_8)) {
			System.setOut(captured);
			Main.main(args);
		} finally {
			System.setOut(originalOut);
		}
		return buffer.toString(StandardCharsets.UTF_8);
	}
}
