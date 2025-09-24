package com.mycompany.geminiai;

import java.io.IOException;

public final class FrontEndLauncher {

    private FrontEndLauncher() {
    }

    public static void main(String[] args) {
        try {
            ChatAssistantFactory assistantFactory = new LangchainAssistantFactory();
            FrontEndServer.start(assistantFactory);

            System.out.println("Server is running. Press Ctrl+C to stop.");

            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.out.println("\nShutdown requested. Cleaning up...");
                FrontEndServer.stop();
            }));

            Thread.currentThread().join();

        } catch (IOException e) {
            System.err.println("Failed to start HTTP server: " + e.getMessage());
            e.printStackTrace();
            System.exit(1);
        } catch (IllegalStateException e) {
            System.err.println("Failed to initialize assistant: " + e.getMessage());
            System.exit(1);
        } catch (InterruptedException e) {
            System.out.println("\nServer interrupted. Shutting down...");
            FrontEndServer.stop();
            Thread.currentThread().interrupt();
        }
    }
}
