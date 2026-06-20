import java.util.Scanner;
import java.util.Set;
import java.util.List;
import java.util.ArrayList;
import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;

public class Main {
    static String currentDir = System.getProperty("user.dir");

    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        Set<String> builtins = Set.of("echo", "exit", "type", "pwd", "cd");

        while (true) {
            System.out.print("$ ");
            System.out.flush();
            String input = scanner.nextLine().trim();
            List<String> tokens = tokenize(input);
            if (tokens.isEmpty()) continue;

            // Check for redirection
            String redirectFile = null;
            List<String> cmdTokens = new ArrayList<>();
            for (int i = 0; i < tokens.size(); i++) {
                String t = tokens.get(i);
                if (t.equals(">") || t.equals("1>")) {
                    if (i + 1 < tokens.size()) {
                        redirectFile = tokens.get(i + 1);
                        i++; // skip filename
                    }
                } else {
                    cmdTokens.add(t);
                }
            }

            PrintStream originalOut = System.out;
            if (redirectFile != null) {
                File f = new File(redirectFile);
                f.getParentFile().mkdirs();
                System.setOut(new PrintStream(new FileOutputStream(f)));
            }

            String cmd = cmdTokens.get(0);

            if (cmd.equals("exit") || input.equals("exit 0")) {
                System.exit(0);
            } else if (cmd.equals("echo")) {
                List<String> echoArgs = cmdTokens.subList(1, cmdTokens.size());
                System.out.println(String.join(" ", echoArgs));
            } else if (cmd.equals("pwd")) {
                System.out.println(currentDir);
            } else if (cmd.equals("cd")) {
                String path = cmdTokens.get(1);
                if (path.equals("~")) {
                    path = System.getenv("HOME");
                }
                File dir = new File(path);
                if (!dir.isAbsolute()) {
                    dir = new File(currentDir, path);
                }
                if (dir.isDirectory()) {
                    currentDir = dir.getCanonicalPath();
                } else {
                    System.err.println("cd: " + path + ": No such file or directory");
                }
            } else if (cmd.equals("type")) {
                String arg = cmdTokens.get(1);
                if (builtins.contains(arg)) {
                    System.out.println(arg + " is a shell builtin");
                } else {
                    String path = findInPath(arg);
                    if (path != null) {
                        System.out.println(arg + " is " + path);
                    } else {
                        System.out.println(arg + ": not found");
                    }
                }
            } else {
                String path = findInPath(cmd);
                if (path != null) {
                    ProcessBuilder pb = new ProcessBuilder(cmdTokens);
                    pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                    if (redirectFile != null) {
                        pb.redirectOutput(new File(redirectFile));
                    } else {
                        pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                    }
                    pb.directory(new File(currentDir));
                    Process p = pb.start();
                    p.waitFor();
                } else {
                    System.err.println(cmd + ": command not found");
                }
            }

            if (redirectFile != null) {
                System.out.flush();
                System.setOut(originalOut);
            }
        }
    }

    static List<String> tokenize(String input) {
        List<String> tokens = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        int i = 0;
        while (i < input.length()) {
            char c = input.charAt(i);
            if (c == '\'') {
                i++;
                while (i < input.length() && input.charAt(i) != '\'') {
                    current.append(input.charAt(i));
                    i++;
                }
                i++;
            } else if (c == '"') {
                i++;
                while (i < input.length() && input.charAt(i) != '"') {
                    current.append(input.charAt(i));
                    i++;
                }
                i++;
            } else if (c == '\\') {
                i++;
                if (i < input.length()) {
                    current.append(input.charAt(i));
                    i++;
                }
            } else if (c == ' ' || c == '\t') {
                if (current.length() > 0) {
                    tokens.add(current.toString());
                    current.setLength(0);
                }
                i++;
            } else {
                current.append(c);
                i++;
            }
        }
        if (current.length() > 0) tokens.add(current.toString());
        return tokens;
    }

    static String findInPath(String cmd) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) return null;
        for (String dir : pathEnv.split(":")) {
            File f = new File(dir, cmd);
            if (f.exists() && f.canExecute()) {
                return f.getAbsolutePath();
            }
        }
        return null;
    }
}