import java.util.Scanner;
import java.util.Set;
import java.io.File;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner scanner = new Scanner(System.in);
        Set<String> builtins = Set.of("echo", "exit", "type", "pwd");

        while (true) {
            System.out.print("$ ");
            System.out.flush();
            String input = scanner.nextLine().trim();
            String[] parts = input.split("\\s+");
            String cmd = parts[0];

            if (cmd.equals("exit") || input.equals("exit 0")) {
                System.exit(0);
            } else if (cmd.equals("echo")) {
                System.out.println(input.substring(5));
            } else if (cmd.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            } else if (cmd.equals("type")) {
                String arg = parts[1];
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
                    ProcessBuilder pb = new ProcessBuilder(parts);
                    pb.inheritIO();
                    Process p = pb.start();
                    p.waitFor();
                } else {
                    System.out.println(cmd + ": command not found");
                }
            }
        }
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