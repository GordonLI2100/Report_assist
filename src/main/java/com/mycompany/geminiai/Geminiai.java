package com.mycompany.geminiai;

import java.io.IOException;

public class Geminiai {

    public static void main(String[] args) {
        try {
            // Start the HTTP server
            ChatAssistantFactory assistantFactory = new LangchainAssistantFactory();
            com.mycompany.geminiai.FrontEndServer.start(assistantFactory);

            // Keep the server running
            System.out.println("Server is running. Press Ctrl+C to stop.");

            // Add shutdown hook for graceful shutdown
            Runtime.getRuntime().addShutdownHook(new Thread(() -> {
                System.out.println("\nShutting down server...");
                com.mycompany.geminiai.FrontEndServer.stop();
            }));

            // Keep the main thread alive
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
            com.mycompany.geminiai.FrontEndServer.stop();
            Thread.currentThread().interrupt();
        }
    }
}
