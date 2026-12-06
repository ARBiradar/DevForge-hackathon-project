package com.devforge;

import com.devforge.cli.DevForgeCliCommand;
import com.devforge.config.DevForgeProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.ConfigurableApplicationContext;
import picocli.CommandLine;

import java.util.Arrays;
import java.util.Set;

@SpringBootApplication
@EnableConfigurationProperties(DevForgeProperties.class)
public class DevForgeApplication {
    private static final Set<String> CLI_COMMANDS = Set.of(
            "ingest", "analyze", "generate", "solve", "test", "validate",
            "publish", "run-all", "benchmark", "reproduce", "sync-users",
            "--help", "-h", "--version", "-V"
    );

    public static void main(String[] args) {
        if (args.length > 0 && CLI_COMMANDS.contains(args[0])) {
            ConfigurableApplicationContext ctx = new SpringApplicationBuilder(DevForgeApplication.class)
                    .web(WebApplicationType.NONE)
                    .run();
            int exitCode = 1;
            try {
                DevForgeCliCommand cli = ctx.getBean(DevForgeCliCommand.class);
                exitCode = new CommandLine(cli).execute(args);
            } finally {
                SpringApplication.exit(ctx);
            }
            System.exit(exitCode);
        } else {
            SpringApplication.run(DevForgeApplication.class, args);
        }
    }
}
