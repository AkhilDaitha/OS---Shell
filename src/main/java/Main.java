import org.jline.reader.Candidate;
import org.jline.reader.Completer;
import org.jline.reader.LineReader;
import org.jline.reader.LineReaderBuilder;
import org.jline.reader.ParsedLine;
import org.jline.terminal.Terminal;
import org.jline.terminal.TerminalBuilder;

import java.io.IOException;
import java.util.List;
import java.util.Scanner;

public class Main {
    public static void main(String[] args) {
        // Unbuffered output configuration (standard for Codecrafters/shell testers)
        System.out.print("\033[H\033[2J");
        System.out.flush();

        try {
            // 1. Initialize JLine Terminal and LineReader
            Terminal terminal = TerminalBuilder.builder()
                    .system(true)
                    .build();

            // 2. Define the autocomplete rules
            Completer builtinCompleter = new Completer() {
                @Override
                public void complete(LineReader reader, ParsedLine line, List<Candidate> candidates) {
                    String word = line.word();

                    // Ensure we only try to complete if the user started typing
                    if (word != null && !word.isEmpty()) {
                        // Check match for 'echo'
                        if ("echo".startsWith(word)) {
                            // Suffix " " forces a trailing space after completion
                            candidates.add(new Candidate("echo", "echo", null, null, " ", null, true));
                        }
                        // Check match for 'exit'
                        if ("exit".startsWith(word)) {
                            candidates.add(new Candidate("exit", "exit", null, null, " ", null, true));
                        }
                    }
                }
            };

            // 3. Build the LineReader with our custom completer
            LineReader lineReader = LineReaderBuilder.builder()
                    .terminal(terminal)
                    .completer(builtinCompleter)
                    .build();

            // 4. Your REPL loop using lineReader instead of Scanner
            while (true) {
                // Read line automatically prints the prompt and handles Tab keys underneath
                String input = lineReader.readLine("$ ");
                
                if (input == null || input.trim().isEmpty()) {
                    continue;
                }

                input = input.trim();

                // Your existing command evaluation logic goes here
                if (input.equals("exit 0")) {
                    System.exit(0);
                } else if (input.startsWith("echo ")) {
                    System.out.println(input.substring(5));
                } else {
                    System.out.println(input + ": command not found");
                }
            }

        } catch (IOException e) {
            // Fallback to basic scanner if terminal initialization fails
            Scanner scanner = new Scanner(System.util);
            // ... existing fallback loop
        }
    }
}