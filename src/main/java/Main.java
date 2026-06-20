import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Optional;
import java.util.Scanner;
import java.util.Set;

public class Main {

    private static final Set<String> BUILTINS = Set.of("echo", "exit", "type", "pwd", "cd", "jobs");
    private static Path currentDirectory = Paths.get("").toAbsolutePath();

    private static class BackgroundJob {
        int javaJobNumber;
        long pid;
        Process process; 
        String commandString;
        String status; 
        boolean wasReportedDone = false;

        BackgroundJob(int javaJobNumber, long pid, Process process, String commandString, String status) {
            this.javaJobNumber = javaJobNumber;
            this.pid = pid;
            this.process = process;
            this.commandString = commandString;
            this.status = status;
        }
    }

    private static final List<BackgroundJob> activeJobs = new ArrayList<>();

    public static void main(String[] args) {
        // Intercept pipeline built-in isolated worker processes
        if (args.length > 0 && args[0].equals("--internal-builtin")) {
            try {
                executeInternalSubprocessBuiltin(Arrays.copyOfRange(args, 1, args.length));
            } catch (Exception e) {
                e.printStackTrace();
            }
            System.exit(0);
        }

        System.out.print("\033[H\033[2J");
        System.out.flush();

        Scanner scanner = new Scanner(System.in);

        try {
            while (true) {
                reapBackgroundJobs(false);

                System.out.print("$ ");
                System.out.flush();

                if (!scanner.hasNextLine()) {
                    break;
                }

                String line = scanner.nextLine();
                run(line);
            }
        } catch (Exception e) {
            e.printStackTrace();
        } finally {
            scanner.close();
        }
    }

    private static void executeInternalSubprocessBuiltin(String[] argsArray) throws IOException {
        if (argsArray.length == 0) return;
        List<String> args = new ArrayList<>(Arrays.asList(argsArray));
        String command = args.get(0);

        switch (command) {
            case "echo" -> {
                String output = String.join(" ", args.subList(1, args.size()));
                System.out.println(output);
            }
            case "pwd" -> {
                System.out.println(currentDirectory.toString());
            }
            case "type" -> {
                if (args.size() < 2) return;
                String name = args.get(1);
                if (BUILTINS.contains(name)) {
                    System.out.println(name + " is a shell builtin");
                } else {
                    Optional<Path> executable = resolveCommand(name);
                    if (executable.isPresent()) {
                        System.out.println(name + " is " + executable.get().toAbsolutePath());
                    } else {
                        System.out.println(name + ": not found");
                    }
                }
            }
        }
        System.out.flush();
    }

    public static void run(String line) throws IOException, InterruptedException {
        if (line == null || line.trim().isEmpty()) {
            return;
        }

        String rawCommandText = line.trim();

        List<String> args = parseArguments(line);
        if (args.isEmpty()) {
            return;
        }

        boolean runInBackground = false;
        if (args.get(args.size() - 1).equals("&")) {
            runInBackground = true;
            args.remove(args.size() - 1);
        }

        int redirectIndex = -1;
        int errorRedirectIndex = -1;

        for (int i = 0; i < args.size(); i++) {
            if (args.get(i).equals(">")
                    || args.get(i).equals("1>")
                    || args.get(i).equals(">>")
                    || args.get(i).equals("1>>")) {
                redirectIndex = i;
            }

            if (args.get(i).equals("2>") || args.get(i).equals("2>>")) {
                errorRedirectIndex = i;
            }
        }

        boolean appendOutput = false;
        if (redirectIndex != -1) {
            appendOutput = args.get(redirectIndex).equals(">>") || args.get(redirectIndex).equals("1>>");
        }

        boolean appendError = false;
        if (errorRedirectIndex != -1) {
            appendError = args.get(errorRedirectIndex).equals("2>>");
        }

        if (args.isEmpty()) {
            return;
        }

        if (args.contains("|")) {
            runPipeline(args, redirectIndex, errorRedirectIndex, appendOutput, appendError, runInBackground, rawCommandText);
            return;
        }

        String command = args.get(0);

        switch (command) {
            case "exit" -> {
                int status = 0;
                if (args.size() > 1) {
                    status = Integer.parseInt(args.get(1));
                }
                System.exit(status);
            }

            case "echo" -> {
                int endIndex = args.size();
                if (redirectIndex != -1) {
                    endIndex = Math.min(endIndex, redirectIndex);
                }
                if (errorRedirectIndex != -1) {
                    endIndex = Math.min(endIndex, errorRedirectIndex);
                }

                String output = String.join(" ", args.subList(1, endIndex));
                if (errorRedirectIndex != -1) {
                    if (appendError) {
                        Files.writeString(
                                Paths.get(args.get(errorRedirectIndex + 1)),
                                "",
                                java.nio.file.StandardOpenOption.CREATE,
                                java.nio.file.StandardOpenOption.APPEND);
                    } else {
                        Files.writeString(Paths.get(args.get(errorRedirectIndex + 1)), "");
                    }
                }
                if (redirectIndex != -1) {
                    if (appendOutput) {
                        Files.writeString(
                                Paths.get(args.get(redirectIndex + 1)),
                                output + System.lineSeparator(),
                                java.nio.file.StandardOpenOption.CREATE,
                                java.nio.file.StandardOpenOption.APPEND);
                    } else {
                        Files.writeString(
                                Paths.get(args.get(redirectIndex + 1)),
                                output + System.lineSeparator());
                    }
                } else {
                    System.out.println(output);
                }
            }

            case "type" -> {
                if (redirectIndex != -1) {
                    String name = args.get(1);
                    String output;

                    if (BUILTINS.contains(name)) {
                        output = name + " is a shell builtin";
                    } else {
                        Optional<Path> executable = resolveCommand(name);
                        if (executable.isPresent()) {
                            output = name + " is " + executable.get().toAbsolutePath();
                        } else {
                            output = name + ": not found";
                        }
                    }

                    Files.writeString(
                            Paths.get(args.get(redirectIndex + 1)),
                            output + System.lineSeparator());
                } else {
                    handleType(args);
                }
            }

            case "pwd" -> {
                String output = currentDirectory.toString();
                if (redirectIndex != -1) {
                    Files.writeString(
                            Paths.get(args.get(redirectIndex + 1)),
                            output + System.lineSeparator());
                } else {
                    System.out.println(output);
                }
            }

            case "cd" -> handleCd(args);

            case "jobs" -> {
                reapBackgroundJobs(true);
            }

            default -> {
                if (resolveCommand(command).isPresent()) {
                    runExternal(args, redirectIndex, errorRedirectIndex, appendOutput, appendError, runInBackground, rawCommandText);
                } else {
                    System.out.println(command + ": command not found");
                }
            }
        }
    }

    private static void reapBackgroundJobs(boolean printAllRemaining) {
        for (BackgroundJob job : activeJobs) {
            if (!job.process.isAlive() && job.status.equals("Running")) {
                job.status = "Done";
                if (job.commandString.endsWith(" &")) {
                    job.commandString = job.commandString.substring(0, job.commandString.length() - 2);
                }
            }
        }

        int totalJobs = activeJobs.size();
        for (int i = 0; i < totalJobs; i++) {
            BackgroundJob job = activeJobs.get(i);
            
            boolean shouldPrint = printAllRemaining || job.status.equals("Done");

            if (shouldPrint) {
                char marker = ' ';
                if (i == totalJobs - 1) {
                    marker = '+';
                } else if (i == totalJobs - 2) {
                    marker = '-';
                }

                System.out.printf("[%d]%c %-24s%s\n", job.javaJobNumber, marker, job.status, job.commandString);
            }

            if (job.status.equals("Done")) {
                job.wasReportedDone = true;
            }
        }
        System.out.flush();

        Iterator<BackgroundJob> iterator = activeJobs.iterator();
        while (iterator.hasNext()) {
            if (iterator.next().wasReportedDone) {
                iterator.remove();
            }
        }
    }

    private static void runPipeline(
            List<String> args,
            int redirectIndex,
            int errorRedirectIndex,
            boolean appendOutput,
            boolean appendError,
            boolean runInBackground,
            String rawCommandText) throws IOException, InterruptedException {

        // 1. Fragment multi-stage commands across an infinite number of '|' symbols
        List<List<String>> commandsTokens = new ArrayList<>();
        List<String> currentCmd = new ArrayList<>();

        for (String arg : args) {
            if (arg.equals("|")) {
                if (!currentCmd.isEmpty()) {
                    commandsTokens.add(new ArrayList<>(currentCmd));
                    currentCmd.clear();
                }
            } else {
                currentCmd.add(arg);
            }
        }
        if (!currentCmd.isEmpty()) {
            commandsTokens.add(currentCmd);
        }

        List<ProcessBuilder> builders = new ArrayList<>();
        String javaClassPath = System.getProperty("java.class.path");

        for (int i = 0; i < commandsTokens.size(); i++) {
            List<String> cmdArgs = commandsTokens.get(i);
            
            // Clean redirection tokens safely out of the executable argument arrays
            if (i == commandsTokens.size() - 1) {
                int cutIndex = cmdArgs.size();
                for (int j = 0; j < cmdArgs.size(); j++) {
                    if (cmdArgs.get(j).equals(">") || cmdArgs.get(j).equals("1>") || cmdArgs.get(j).equals(">>") || cmdArgs.get(j).equals("1>>") ||
                        cmdArgs.get(j).equals("2>") || cmdArgs.get(j).equals("2>>")) {
                        cutIndex = Math.min(cutIndex, j);
                    }
                }
                cmdArgs = cmdArgs.subList(0, cutIndex);
            }

            ProcessBuilder builder;
            String firstToken = cmdArgs.get(0);

            if (BUILTINS.contains(firstToken)) {
                List<String> workerCmd = new ArrayList<>();
                workerCmd.add("java");
                workerCmd.add("-cp");
                workerCmd.add(javaClassPath);
                workerCmd.add("Main");
                workerCmd.add("--internal-builtin");
                workerCmd.addAll(cmdArgs);
                builder = new ProcessBuilder(workerCmd);
            } else {
                builder = new ProcessBuilder(cmdArgs);
            }

            builder.directory(currentDirectory.toFile());
            
            // Allow intermediate pipeline segments to report standard errors natively to console streams
            builder.redirectError(ProcessBuilder.Redirect.INHERIT);
            builders.add(builder);
        }

        // Apply redirection flags selectively on the final pipeline sink segment
        ProcessBuilder lastBuilder = builders.get(builders.size() - 1);
        if (redirectIndex != -1) {
            String targetFile = args.get(redirectIndex + 1);
            if (appendOutput) {
                lastBuilder.redirectOutput(ProcessBuilder.Redirect.appendTo(new File(targetFile)));
            } else {
                lastBuilder.redirectOutput(new File(targetFile));
            }
        } else {
            lastBuilder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        if (errorRedirectIndex != -1) {
            String targetErrorFile = args.get(errorRedirectIndex + 1);
            if (appendError) {
                lastBuilder.redirectError(ProcessBuilder.Redirect.appendTo(new File(targetErrorFile)));
            } else {
                lastBuilder.redirectError(new File(targetErrorFile));
            }
        }

        // Start the chained sequence using Java's built-in process streaming orchestration engine
        List<Process> pipeline = ProcessBuilder.startPipeline(builders);
        Process lastProcess = pipeline.get(pipeline.size() - 1);

        if (runInBackground) {
            for (BackgroundJob job : activeJobs) {
                if (!job.process.isAlive() && job.status.equals("Running")) {
                    job.status = "Done";
                }
            }

            int assignedJobNumber = 1;
            int highestNum = 0;
            boolean hasActiveJobs = false;

            for (BackgroundJob job : activeJobs) {
                if (!job.wasReportedDone) {
                    hasActiveJobs = true;
                    if (job.javaJobNumber > highestNum) {
                        highestNum = job.javaJobNumber;
                    }
                }
            }

            if (hasActiveJobs) {
                assignedJobNumber = highestNum + 1;
            }

            long pid = lastProcess.pid();
            System.out.println("[" + assignedJobNumber + "] " + pid);
            System.out.flush();

            activeJobs.add(new BackgroundJob(assignedJobNumber, pid, lastProcess, rawCommandText, "Running"));
        } else {
            // Block terminal interface loop until the final pipeline process completely finishes
            lastProcess.waitFor();
        }
    }

    private static List<String> parseArguments(String line) {
        List<String> args = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;

        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);

            if (c == '\'' && !inDoubleQuotes) {
                inSingleQuotes = !inSingleQuotes;
                continue;
            }

            if (c == '"' && !inSingleQuotes) {
                inDoubleQuotes = !inDoubleQuotes;
                continue;
            }

            if (c == '\\' && inDoubleQuotes) {
                if (i + 1 < line.length()) {
                    char next = line.charAt(i + 1);
                    if (next == '"' || next == '\\') {
                        current.append(next);
                        i++;
                        continue;
                    }
                    current.append('\\');
                    continue;
                }
            }

            if (c == '\\' && !inSingleQuotes && !inDoubleQuotes) {
                if (i + 1 < line.length()) {
                    current.append(line.charAt(i + 1));
                    i++;
                }
                continue;
            }

            if (Character.isWhitespace(c) && !inSingleQuotes && !inDoubleQuotes) {
                if (current.length() > 0) {
                    args.add(current.toString());
                    current.setLength(0);
                }
            } else {
                current.append(c);
            }
        }

        if (current.length() > 0) {
            args.add(current.toString());
        }

        return args;
    }

    private static void handleType(List<String> args) {
        if (args.size() < 2) {
            return;
        }

        String name = args.get(1);
        if (BUILTINS.contains(name)) {
            System.out.println(name + " is a shell builtin");
            return;
        }

        Optional<Path> executable = resolveCommand(name);
        if (executable.isPresent()) {
            System.out.println(name + " is " + executable.get().toAbsolutePath());
        } else {
            System.out.println(name + ": not found");
        }
    }

    private static void handleCd(List<String> args) throws IOException {
        String target;
        if (args.size() < 2) {
            target = System.getenv("HOME");
        } else {
            target = args.get(1);
            if (target.equals("~")) {
                target = System.getenv("HOME");
            }
        }

        Path next;
        if (Paths.get(target).isAbsolute()) {
            next = Paths.get(target).normalize();
        } else {
            next = currentDirectory.resolve(target).normalize();
        }

        if (Files.isDirectory(next)) {
            currentDirectory = next.toRealPath();
        } else {
            System.out.println("cd: " + target + ": No such file or directory");
        }
    }

    private static Optional<Path> resolveCommand(String command) {
        Path direct = Paths.get(command);
        if (direct.isAbsolute() && Files.isExecutable(direct)) {
            return Optional.of(direct);
        }
        return findExecutable(command);
    }

    private static Optional<Path> findExecutable(String command) {
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return Optional.empty();
        }

        return Arrays.stream(pathEnv.split(":"))
                .map(Paths::get)
                .map(dir -> dir.resolve(command))
                .filter(Files::exists)
                .filter(Files::isExecutable)
                .findFirst();
    }

    private static void runExternal(
            List<String> args,
            int redirectIndex,
            int errorRedirectIndex,
            boolean appendOutput,
            boolean appendError,
            boolean runInBackground,
            String rawCommandText)
            throws IOException, InterruptedException {

        int cutIndex = args.size();
        if (redirectIndex != -1) {
            cutIndex = Math.min(cutIndex, redirectIndex);
        }
        if (errorRedirectIndex != -1) {
            cutIndex = Math.min(cutIndex, errorRedirectIndex);
        }

        List<String> commandArgs = args.subList(0, cutIndex);
        ProcessBuilder builder = new ProcessBuilder(commandArgs);
        builder.directory(currentDirectory.toFile());

        if (redirectIndex != -1) {
            if (appendOutput) {
                builder.redirectOutput(
                        ProcessBuilder.Redirect.appendTo(new File(args.get(redirectIndex + 1))));
            } else {
                builder.redirectOutput(new File(args.get(redirectIndex + 1)));
            }
        } else {
            builder.redirectOutput(ProcessBuilder.Redirect.INHERIT);
        }

        if (errorRedirectIndex != -1) {
            if (appendError) {
                builder.redirectError(
                        ProcessBuilder.Redirect.appendTo(new File(args.get(errorRedirectIndex + 1))));
            } else {
                builder.redirectError(new File(args.get(errorRedirectIndex + 1)));
            }
        } else {
            builder.redirectError(ProcessBuilder.Redirect.INHERIT);
        }

        Process process = builder.start();

        if (runInBackground) {
            for (BackgroundJob job : activeJobs) {
                if (!job.process.isAlive() && job.status.equals("Running")) {
                    job.status = "Done";
                }
            }

            int assignedJobNumber = 1;
            int highestNum = 0;
            boolean hasActiveJobs = false;

            for (BackgroundJob job : activeJobs) {
                if (!job.wasReportedDone) {
                    hasActiveJobs = true;
                    if (job.javaJobNumber > highestNum) {
                        highestNum = job.javaJobNumber;
                    }
                }
            }

            if (hasActiveJobs) {
                assignedJobNumber = highestNum + 1;
            }

            long pid = process.pid();
            System.out.println("[" + assignedJobNumber + "] " + pid);
            System.out.flush();

            activeJobs.add(new BackgroundJob(assignedJobNumber, pid, process, rawCommandText, "Running"));
        } else {
            process.waitFor();
        }
    }
}