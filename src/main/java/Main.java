import java.util.Scanner;

public class Main {
    public static void main(String[] args) throws Exception {
        Scanner sc = new Scanner(System.in);

        while (true) {
            System.out.print("$ ");
            if (!sc.hasNextLine()) {
                break;
            }
            String input = sc.nextLine().trim();
            if (input.isEmpty()) {
                continue;
            }

            String[] parts = input.split(" ", 2);
            String command = parts[0];
            String arg = parts.length > 1 ? parts[1] : "";

            if (command.equals("exit")) {
                break;
            } else if (command.equals("echo")) {
                System.out.println(arg);
            } else if (command.equals("type")) {
                String targetCmd = arg.trim();
                if (targetCmd.equals("echo") || targetCmd.equals("exit") || targetCmd.equals("type")) {
                    System.out.println(targetCmd + " is a shell builtin");
                } else {
                    System.out.println(targetCmd + ": not found");
                }
            } else {
                System.out.println(input + ": command not found");
            }
        }
    }
}
