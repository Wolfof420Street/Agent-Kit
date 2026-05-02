rootProject.name = "agentkit-kotlin"

pluginManagement {
    repositories {
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
}

include(
    "agentkit-core",
    "agentkit-cdp-client",
    "agentkit-wallet-cdp",
    "agentkit-actions-wallet",
    "agentkit-actions-defi",
    "agentkit-langchain4j",
    "agentkit-spring-ai",
    "agentkit-mcp",
)
