import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Scanner;

public class Main {
    private static final List<Job> jobsList = new ArrayList<>();

    private static class Job {
        int id;
        long pid;
        String command;
        String status;
        Process process;

        Job(int id, long pid, String command, String status, Process process) {
            this.id = id;
            this.pid = pid;
            this.command = command;
            this.status = status;
            this.process = process;
        }
    }

    private static class PipelineCommand {
        List<String> cleanArgs;
        String redirectOutFile;
        boolean appendOut;
        String redirectErrFile;
        boolean appendErr;

        PipelineCommand(List<String> cleanArgs, String redirectOutFile, boolean appendOut, String redirectErrFile, boolean appendErr) {
            this.cleanArgs = cleanArgs;
            this.redirectOutFile = redirectOutFile;
            this.appendOut = appendOut;
            this.redirectErrFile = redirectErrFile;
            this.appendErr = appendErr;
        }
    }

    private static void reapBackgroundJobs() {
        if (jobsList.isEmpty()) {
            return;
        }
        try {
            Thread.sleep(50);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        boolean anyDone = false;
        for (Job job : jobsList) {
            if (job.status.equals("Running") && job.process != null && !job.process.isAlive()) {
                job.status = "Done";
                anyDone = true;
            }
        }

        if (!anyDone) {
            return;
        }

        for (int i = 0; i < jobsList.size(); i++) {
            Job job = jobsList.get(i);
            if (job.status.equals("Done")) {
                char marker = ' ';
                if (i == jobsList.size() - 1) {
                    marker = '+';
                } else if (i == jobsList.size() - 2) {
                    marker = '-';
                }
                String displayCommand = job.command;
                if (displayCommand.endsWith("&")) {
                    displayCommand = displayCommand.substring(0, displayCommand.length() - 1).trim();
                }
                String statusField = String.format("%-24s", job.status);
                System.out.println("[" + job.id + "]" + marker + "  " + statusField + displayCommand);
            }
        }

        jobsList.removeIf(job -> job.status.equals("Done"));
    }

    private static List<String> getSelfCommand(String builtin, List<String> args) {
        List<String> cmd = new ArrayList<>();
        cmd.add("java");
        cmd.add("--enable-native-access=ALL-UNNAMED");
        cmd.add("--enable-preview");
        try {
            String jarPath = new File(Main.class.getProtectionDomain().getCodeSource().getLocation().toURI()).getAbsolutePath();
            cmd.add("-jar");
            cmd.add(jarPath);
        } catch (Exception e) {
            cmd.add("-jar");
            cmd.add("/tmp/codecrafters-build-shell-java/codecrafters-shell.jar");
        }
        cmd.add("_run_builtin");
        cmd.add(builtin);
        cmd.addAll(args);
        return cmd;
    }

    public static void main(String[] args) throws Exception {
        if (args.length > 0 && args[0].equals("_run_builtin")) {
            String builtin = args[1];
            List<String> cleanArgs = new ArrayList<>();
            for (int i = 2; i < args.length; i++) {
                cleanArgs.add(args[i]);
            }
            if (builtin.equals("echo")) {
                for (int i = 0; i < cleanArgs.size(); i++) {
                    System.out.print(cleanArgs.get(i));
                    if (i < cleanArgs.size() - 1) {
                        System.out.print(" ");
                    }
                }
                System.out.println();
            } else if (builtin.equals("type")) {
                String targetCmd = cleanArgs.size() > 0 ? cleanArgs.get(0) : "";
                if (isBuiltin(targetCmd)) {
                    System.out.println(targetCmd + " is a shell builtin");
                } else {
                    String path = getExecutablePath(targetCmd);
                    if (path != null) {
                        System.out.println(targetCmd + " is " + path);
                    } else {
                        System.out.println(targetCmd + ": not found");
                    }
                }
            } else if (builtin.equals("pwd")) {
                System.out.println(System.getProperty("user.dir"));
            }
            System.exit(0);
        }

        Scanner sc = new Scanner(System.in);

        while (true) {
            reapBackgroundJobs();
            System.out.print("$ ");
            if (!sc.hasNextLine()) {
                break;
            }
            String input = sc.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }

            List<ArgToken> tokens = parseArguments(input);
            boolean background = false;
            if (!tokens.isEmpty()) {
                ArgToken last = tokens.get(tokens.size() - 1);
                if (!last.quoted && last.text.equals("&")) {
                    background = true;
                    tokens.remove(tokens.size() - 1);
                }
            }

            List<List<ArgToken>> pipelineTokensList = new ArrayList<>();
            List<ArgToken> currentCommandTokens = new ArrayList<>();
            for (ArgToken token : tokens) {
                if (!token.quoted && token.text.equals("|")) {
                    pipelineTokensList.add(currentCommandTokens);
                    currentCommandTokens = new ArrayList<>();
                } else {
                    currentCommandTokens.add(token);
                }
            }
            pipelineTokensList.add(currentCommandTokens);

            List<PipelineCommand> pipelineCommands = new ArrayList<>();
            for (List<ArgToken> cmdTokens : pipelineTokensList) {
                String rOutFile = null;
                boolean appOut = false;
                String rErrFile = null;
                boolean appErr = false;
                List<String> cArgs = new ArrayList<>();
                for (int i = 0; i < cmdTokens.size(); i++) {
                    ArgToken token = cmdTokens.get(i);
                    if (!token.quoted && (token.text.equals(">>") || token.text.equals("1>>"))) {
                        if (i + 1 < cmdTokens.size()) {
                            rOutFile = cmdTokens.get(i + 1).text;
                            appOut = true;
                            i++;
                        }
                    } else if (!token.quoted && (token.text.equals(">") || token.text.equals("1>"))) {
                        if (i + 1 < cmdTokens.size()) {
                            rOutFile = cmdTokens.get(i + 1).text;
                            appOut = false;
                            i++;
                        }
                    } else if (!token.quoted && token.text.equals("2>>")) {
                        if (i + 1 < cmdTokens.size()) {
                            rErrFile = cmdTokens.get(i + 1).text;
                            appErr = true;
                            i++;
                        }
                    } else if (!token.quoted && token.text.equals("2>")) {
                        if (i + 1 < cmdTokens.size()) {
                            rErrFile = cmdTokens.get(i + 1).text;
                            appErr = false;
                            i++;
                        }
                    } else {
                        cArgs.add(token.text);
                    }
                }
                pipelineCommands.add(new PipelineCommand(cArgs, rOutFile, appOut, rErrFile, appErr));
            }

            if (pipelineCommands.isEmpty() || pipelineCommands.get(0).cleanArgs.isEmpty()) {
                continue;
            }

            boolean isPipeline = pipelineCommands.size() > 1;
            List<String> cleanArgs = null;
            String redirectOutFile = null;
            boolean appendOut = false;
            String redirectErrFile = null;
            boolean appendErr = false;

            if (!isPipeline) {
                PipelineCommand plc = pipelineCommands.get(0);
                cleanArgs = plc.cleanArgs;
                redirectOutFile = plc.redirectOutFile;
                appendOut = plc.appendOut;
                redirectErrFile = plc.redirectErrFile;
                appendErr = plc.appendErr;
            }

            if (isPipeline) {
                try {
                    List<ProcessBuilder> builders = new ArrayList<>();
                    for (int i = 0; i < pipelineCommands.size(); i++) {
                        PipelineCommand plc = pipelineCommands.get(i);
                        String cmdName = plc.cleanArgs.get(0);
                        List<String> finalArgs;
                        if (isBuiltin(cmdName)) {
                            finalArgs = getSelfCommand(cmdName, plc.cleanArgs.subList(1, plc.cleanArgs.size()));
                        } else {
                            String plcPath = getExecutablePath(cmdName);
                            if (plcPath == null) {
                                System.err.println(cmdName + ": command not found");
                                builders.clear();
                                break;
                            }
                            finalArgs = plc.cleanArgs;
                        }
                        ProcessBuilder pb = new ProcessBuilder(finalArgs);
                        pb.directory(new File(System.getProperty("user.dir")));

                        if (i == 0) {
                            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                        }

                        if (i == pipelineCommands.size() - 1) {
                            if (plc.redirectOutFile != null) {
                                File file = new File(plc.redirectOutFile);
                                if (plc.appendOut) {
                                    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(file));
                                } else {
                                    pb.redirectOutput(ProcessBuilder.Redirect.to(file));
                                }
                            } else {
                                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                            }
                        }

                        if (plc.redirectErrFile != null) {
                            File file = new File(plc.redirectErrFile);
                            if (plc.appendErr) {
                                pb.redirectError(ProcessBuilder.Redirect.appendTo(file));
                            } else {
                                pb.redirectError(ProcessBuilder.Redirect.to(file));
                            }
                        } else {
                            pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                        }

                        builders.add(pb);
                    }

                    if (!builders.isEmpty()) {
                        List<Process> processes = ProcessBuilder.startPipeline(builders);
                        if (background) {
                            int nextJobId = 1;
                            if (!jobsList.isEmpty()) {
                                int maxId = 0;
                                for (Job job : jobsList) {
                                    if (job.id > maxId) {
                                        maxId = job.id;
                                    }
                                }
                                nextJobId = maxId + 1;
                            }
                            Process lastProcess = processes.get(processes.size() - 1);
                            System.out.println("[" + nextJobId + "] " + lastProcess.pid());
                            jobsList.add(new Job(nextJobId, lastProcess.pid(), input, "Running", lastProcess));
                        } else {
                            for (Process p : processes) {
                                p.waitFor();
                            }
                        }
                    }
                } catch (Exception e) {
                }
                continue;
            }

            String command = cleanArgs.get(0);

            PrintStream originalOut = System.out;
            PrintStream originalErr = System.err;
            PrintStream fileOut = null;
            PrintStream fileErr = null;
            try {
                if (redirectOutFile != null) {
                    File file = new File(redirectOutFile);
                    File parent = file.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    fileOut = new PrintStream(new FileOutputStream(file, appendOut));
                    System.setOut(fileOut);
                }
                if (redirectErrFile != null) {
                    File file = new File(redirectErrFile);
                    File parent = file.getParentFile();
                    if (parent != null && !parent.exists()) {
                        parent.mkdirs();
                    }
                    fileErr = new PrintStream(new FileOutputStream(file, appendErr));
                    System.setErr(fileErr);
                }

                if (command.equals("exit")) {
                    break;
                } else if (command.equals("echo")) {
                    for (int i = 1; i < cleanArgs.size(); i++) {
                        System.out.print(cleanArgs.get(i));
                        if (i < cleanArgs.size() - 1) {
                            System.out.print(" ");
                        }
                    }
                    System.out.println();
                } else if (command.equals("pwd")) {
                    System.out.println(System.getProperty("user.dir"));
                } else if (command.equals("cd")) {
                    String targetDir = cleanArgs.size() > 1 ? cleanArgs.get(1) : "";
                    if (targetDir.isEmpty() || targetDir.equals("~")) {
                        targetDir = System.getenv("HOME");
                        if (targetDir == null) {
                            targetDir = System.getProperty("user.home");
                        }
                    } else if (targetDir.startsWith("~/")) {
                        String home = System.getenv("HOME");
                        if (home == null) {
                            home = System.getProperty("user.home");
                        }
                        targetDir = home + targetDir.substring(1);
                    }

                    File dir = new File(targetDir);
                    if (!dir.isAbsolute()) {
                        dir = new File(System.getProperty("user.dir"), targetDir);
                    }

                    if (dir.exists() && dir.isDirectory()) {
                        try {
                            System.setProperty("user.dir", dir.getCanonicalPath());
                        } catch (Exception e) {
                            System.setProperty("user.dir", dir.getAbsolutePath());
                        }
                    } else {
                        System.err.println("cd: " + targetDir + ": No such file or directory");
                    }
                } else if (command.equals("jobs")) {
                    if (!jobsList.isEmpty()) {
                        try {
                            Thread.sleep(50);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        }
                    }
                    for (Job job : jobsList) {
                        if (job.status.equals("Running") && job.process != null && !job.process.isAlive()) {
                            job.status = "Done";
                        }
                    }
                    for (int i = 0; i < jobsList.size(); i++) {
                        Job job = jobsList.get(i);
                        char marker = ' ';
                        if (i == jobsList.size() - 1) {
                            marker = '+';
                        } else if (i == jobsList.size() - 2) {
                            marker = '-';
                        }
                        String displayCommand = job.command;
                        if (job.status.equals("Done")) {
                            if (displayCommand.endsWith("&")) {
                                displayCommand = displayCommand.substring(0, displayCommand.length() - 1).trim();
                            }
                        }
                        String statusField = String.format("%-24s", job.status);
                        System.out.println("[" + job.id + "]" + marker + "  " + statusField + displayCommand);
                    }
                    jobsList.removeIf(job -> job.status.equals("Done"));
                } else if (command.equals("type")) {
                    String targetCmd = cleanArgs.size() > 1 ? cleanArgs.get(1) : "";
                    if (isBuiltin(targetCmd)) {
                        System.out.println(targetCmd + " is a shell builtin");
                    } else {
                        String path = getExecutablePath(targetCmd);
                        if (path != null) {
                            System.out.println(targetCmd + " is " + path);
                        } else {
                            System.out.println(targetCmd + ": not found");
                        }
                    }
                } else {
                    String path = getExecutablePath(command);
                    if (path != null) {
                        try {
                            ProcessBuilder pb = new ProcessBuilder(cleanArgs);
                            pb.directory(new File(System.getProperty("user.dir")));
                            if (redirectOutFile != null) {
                                File file = new File(redirectOutFile);
                                if (appendOut) {
                                    pb.redirectOutput(ProcessBuilder.Redirect.appendTo(file));
                                } else {
                                    pb.redirectOutput(ProcessBuilder.Redirect.to(file));
                                }
                            } else {
                                pb.redirectOutput(ProcessBuilder.Redirect.INHERIT);
                            }
                            if (redirectErrFile != null) {
                                File file = new File(redirectErrFile);
                                if (appendErr) {
                                    pb.redirectError(ProcessBuilder.Redirect.appendTo(file));
                                } else {
                                    pb.redirectError(ProcessBuilder.Redirect.to(file));
                                }
                            } else {
                                pb.redirectError(ProcessBuilder.Redirect.INHERIT);
                            }
                            pb.redirectInput(ProcessBuilder.Redirect.INHERIT);
                            Process process = pb.start();
                              if (background) {
                                  int nextJobId = 1;
                                  if (!jobsList.isEmpty()) {
                                      int maxId = 0;
                                      for (Job job : jobsList) {
                                          if (job.id > maxId) {
                                              maxId = job.id;
                                          }
                                      }
                                      nextJobId = maxId + 1;
                                  }
                                  System.out.println("[" + nextJobId + "] " + process.pid());
                                  jobsList.add(new Job(nextJobId, process.pid(), input, "Running", process));
                              } else {
                                process.waitFor();
                            }
                        } catch (Exception e) {
                            System.err.println(command + ": command not found");
                        }
                    } else {
                        System.err.println(command + ": command not found");
                    }
                }
            } catch (Exception e) {
            } finally {
                if (fileOut != null) {
                    fileOut.close();
                    System.setOut(originalOut);
                }
                if (fileErr != null) {
                    fileErr.close();
                    System.setErr(originalErr);
                }
            }
        }
    }

    private static boolean isBuiltin(String cmd) {
        return cmd.equals("echo") || cmd.equals("exit") || cmd.equals("type") || cmd.equals("pwd") || cmd.equals("cd") || cmd.equals("jobs");
    }

    private static String getExecutablePath(String command) {
        if (command.contains("/") || command.contains(File.separator)) {
            File file = new File(command);
            if (!file.isAbsolute()) {
                file = new File(System.getProperty("user.dir"), command);
            }
            if (file.exists() && file.canExecute() && file.isFile()) {
                return file.getAbsolutePath();
            }
            return null;
        }
        String pathEnv = System.getenv("PATH");
        if (pathEnv == null) {
            return null;
        }
        String[] dirs = pathEnv.split(File.pathSeparator);
        for (String dir : dirs) {
            File file = new File(dir, command);
            if (file.exists() && file.canExecute() && file.isFile()) {
                return file.getAbsolutePath();
            }
        }
        return null;
    }

    private static class ArgToken {
        String text;
        boolean quoted;

        ArgToken(String text, boolean quoted) {
            this.text = text;
            this.quoted = quoted;
        }
    }

    private static List<ArgToken> parseArguments(String input) {
        List<ArgToken> tokens = new ArrayList<>();
        StringBuilder currentArg = null;
        boolean inSingleQuotes = false;
        boolean inDoubleQuotes = false;
        boolean currentQuoted = false;

        for (int i = 0; i < input.length(); i++) {
            char c = input.charAt(i);
            if (c == '\'') {
                if (inDoubleQuotes) {
                    currentArg.append(c);
                } else {
                    inSingleQuotes = !inSingleQuotes;
                    currentQuoted = true;
                    if (currentArg == null) {
                        currentArg = new StringBuilder();
                    }
                }
            } else if (c == '"') {
                if (inSingleQuotes) {
                    currentArg.append(c);
                } else {
                    inDoubleQuotes = !inDoubleQuotes;
                    currentQuoted = true;
                    if (currentArg == null) {
                        currentArg = new StringBuilder();
                    }
                }
            } else if (c == '\\') {
                if (inSingleQuotes) {
                    currentArg.append(c);
                } else if (inDoubleQuotes) {
                    if (i + 1 < input.length()) {
                        char nextChar = input.charAt(i + 1);
                        if (nextChar == '"' || nextChar == '\\' || nextChar == '$' || nextChar == '`') {
                            i++;
                            currentArg.append(nextChar);
                        } else {
                            currentArg.append(c);
                        }
                    } else {
                        currentArg.append(c);
                    }
                } else {
                    if (i + 1 < input.length()) {
                        i++;
                        char nextChar = input.charAt(i);
                        if (currentArg == null) {
                            currentArg = new StringBuilder();
                        }
                        currentArg.append(nextChar);
                    }
                }
            } else if (Character.isWhitespace(c)) {
                if (inSingleQuotes || inDoubleQuotes) {
                    currentArg.append(c);
                } else {
                    if (currentArg != null) {
                        tokens.add(new ArgToken(currentArg.toString(), currentQuoted));
                        currentArg = null;
                        currentQuoted = false;
                    }
                }
            } else {
                if (currentArg == null) {
                    currentArg = new StringBuilder();
                }
                currentArg.append(c);
            }
        }

        if (currentArg != null) {
            tokens.add(new ArgToken(currentArg.toString(), currentQuoted));
        }

        return tokens;
    }
}
