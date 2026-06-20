import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

public class Main {
    private static final List<String> BUILTINS = List.of("echo", "exit");

    public static void main(String[] args) {
        // Clear screen (standard starter behavior)
        System.out.print("\033[H\033[2J");
        System.out.flush();

        try {
            while (true) {
                System.out.print("$ ");
                System.out.flush();

                String input = readLineWithTabs();
                if (input == null) break;

                input = input.trim();
                if (input.isEmpty()) continue;

                // Handle commands
                if (input.equals("exit 0")) {
                    System.exit(0);
                } else if (input.startsWith("echo ")) {
                    System.out.println(input.substring(5));
                } else {
                    System.out.println(input + ": command not found");
                }
            }
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    /**
     * Reads a line of input character-by-character in raw mode to intercept <TAB> keys.
     */
    private static String readLineWithTabs() throws IOException, InterruptedException {
        StringBuilder currentLine = new StringBuilder();
        InputStream in = System.in;

        // Set terminal to raw mode so we can read keystrokes without waiting for Enter
        setTerminalRawMode(true);

        try {
            while (true) {
                int ch = in.read();

                if (ch == -1 || ch == 4) { // Ctrl+D or EOF
                    return null;
                }
                if (ch == 10 || ch == 13) { // Enter key (\n or \r)
                    System.out.print("\n");
                    System.out.flush();
                    break;
                }
                if (ch == 9) { // Tab key (\t)
                    String currentText = currentLine.toString();
                    
                    // Look for potential matches among builtins
                    List<String> matches = new ArrayList<>();
                    for (String builtin : BUILTINS) {
                        if (builtin.startsWith(currentText) && !currentText.isEmpty()) {
                            matches.add(builtin);
                        }
                    }

                    // If there's an exact single match, autocomplete it
                    if (matches.size() == 1) {
                        String completion = matches.get(0);
                        String remainder = completion.substring(currentText.length()) + " ";
                        
                        // Print the completion and the trailing space to the terminal
                        System.out.print(remainder);
                        System.out.flush();
                        
                        // Update our string buffer
                        currentLine.append(remainder);
                    }
                    // If matches.size() > 1 or 0, we do nothing (per current stage instructions)
                } 
                else if (ch == 127 || ch == 8) { // Backspace handling
                    if (currentLine.length() > 0) {
                        currentLine.deleteCharAt(currentLine.length() - 1);
                        // Erase character from terminal: Backspace, Space, Backspace
                        System.out.print("\b \b");
                        System.out.flush();
                    }
                } 
                else { // Normal character typed
                    currentLine.append((char) ch);
                    System.out.print((char) ch);
                    System.out.flush();
                }
            }
        } finally {
            // CRITICAL: Always reset terminal back to normal line-buffered mode
            setTerminalRawMode(false);
        }

        return currentLine.toString();
    }

    /**
     * Executes the system 'stty' command to toggle raw/canonical terminal state.
     */
    private static void setTerminalRawMode(boolean raw) throws IOException, InterruptedException {
        String[] cmd = raw 
            ? new String[]{"/bin/sh", "-c", "stty -g < /dev/tty && stty raw -echo < /dev/tty"}
            : new String[]{"/bin/sh", "-c", "stty sane < /dev/tty"};
        
        Process process = Runtime.getRuntime().exec(cmd);
        process.waitFor();
    }
}