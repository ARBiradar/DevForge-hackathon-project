package com.devforge.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import java.math.BigDecimal;
import java.util.List;

@ConfigurationProperties(prefix = "devforge")
public class DevForgeProperties {
    private Security security = new Security();
    private Storage storage = new Storage();
    private Git git = new Git();
    private Sandbox sandbox = new Sandbox();
    private PythonWorker pythonWorker = new PythonWorker();
    private Ai ai = new Ai();

    public Security getSecurity() { return security; }
    public void setSecurity(Security security) { this.security = security; }
    public Storage getStorage() { return storage; }
    public void setStorage(Storage storage) { this.storage = storage; }
    public Git getGit() { return git; }
    public void setGit(Git git) { this.git = git; }
    public Sandbox getSandbox() { return sandbox; }
    public void setSandbox(Sandbox sandbox) { this.sandbox = sandbox; }
    public PythonWorker getPythonWorker() { return pythonWorker; }
    public void setPythonWorker(PythonWorker pythonWorker) { this.pythonWorker = pythonWorker; }
    public Ai getAi() { return ai; }
    public void setAi(Ai ai) { this.ai = ai; }

    public static class Security {
        private String jwtSecret;
        private long jwtExpirationSeconds = 28800;
        private String adminUsername = "admin";
        private String adminPassword = "admin123!";
        private String authorUsername = "author";
        private String authorPassword = "author123!";
        private boolean syncSeedPasswords = false;
        private boolean cookieSecure = false;
        private List<String> corsAllowedOrigins = List.of("http://localhost:*", "http://127.0.0.1:*");

        public String getJwtSecret() { return jwtSecret; }
        public void setJwtSecret(String jwtSecret) { this.jwtSecret = jwtSecret; }
        public long getJwtExpirationSeconds() { return jwtExpirationSeconds; }
        public void setJwtExpirationSeconds(long jwtExpirationSeconds) { this.jwtExpirationSeconds = jwtExpirationSeconds; }
        public String getAdminUsername() { return adminUsername; }
        public void setAdminUsername(String adminUsername) { this.adminUsername = adminUsername; }
        public String getAdminPassword() { return adminPassword; }
        public void setAdminPassword(String adminPassword) { this.adminPassword = adminPassword; }
        public String getAuthorUsername() { return authorUsername; }
        public void setAuthorUsername(String authorUsername) { this.authorUsername = authorUsername; }
        public String getAuthorPassword() { return authorPassword; }
        public void setAuthorPassword(String authorPassword) { this.authorPassword = authorPassword; }
        public boolean isSyncSeedPasswords() { return syncSeedPasswords; }
        public void setSyncSeedPasswords(boolean syncSeedPasswords) { this.syncSeedPasswords = syncSeedPasswords; }
        public boolean isCookieSecure() { return cookieSecure; }
        public void setCookieSecure(boolean cookieSecure) { this.cookieSecure = cookieSecure; }
        public List<String> getCorsAllowedOrigins() { return corsAllowedOrigins; }
        public void setCorsAllowedOrigins(List<String> corsAllowedOrigins) { this.corsAllowedOrigins = corsAllowedOrigins; }
    }

    public static class Storage {
        private String rootDir = "./data/artifacts";
        private String workspacesDir = "./data/workspaces";
        private String mavenCacheDir = "";
        private String dockerWorkspacesVolume = "";
        private String dockerMavenCacheVolume = "";

        public String getRootDir() { return rootDir; }
        public void setRootDir(String rootDir) { this.rootDir = rootDir; }
        public String getWorkspacesDir() { return workspacesDir; }
        public void setWorkspacesDir(String workspacesDir) { this.workspacesDir = workspacesDir; }
        public String getMavenCacheDir() { return mavenCacheDir; }
        public void setMavenCacheDir(String mavenCacheDir) { this.mavenCacheDir = mavenCacheDir; }
        public String getDockerWorkspacesVolume() { return dockerWorkspacesVolume; }
        public void setDockerWorkspacesVolume(String dockerWorkspacesVolume) { this.dockerWorkspacesVolume = dockerWorkspacesVolume; }
        public String getDockerMavenCacheVolume() { return dockerMavenCacheVolume; }
        public void setDockerMavenCacheVolume(String dockerMavenCacheVolume) { this.dockerMavenCacheVolume = dockerMavenCacheVolume; }
    }

    public static class Git {
        private boolean allowLocalFixtures = true;
        private String fixturesRoot = "../fixtures";
        private String githubToken = "";
        private List<String> credentialHosts = List.of("github.com", "api.github.com");
        private int cloneTimeoutSeconds = 60;
        private long maxRepoSizeBytes = 209_715_200L;
        private long maxZipSizeBytes = 104_857_600L;

        public boolean isAllowLocalFixtures() { return allowLocalFixtures; }
        public void setAllowLocalFixtures(boolean allowLocalFixtures) { this.allowLocalFixtures = allowLocalFixtures; }
        public String getFixturesRoot() { return fixturesRoot; }
        public void setFixturesRoot(String fixturesRoot) { this.fixturesRoot = fixturesRoot; }
        public String getGithubToken() { return githubToken; }
        public void setGithubToken(String githubToken) { this.githubToken = githubToken; }
        public List<String> getCredentialHosts() { return credentialHosts; }
        public void setCredentialHosts(List<String> credentialHosts) { this.credentialHosts = credentialHosts; }
        public int getCloneTimeoutSeconds() { return cloneTimeoutSeconds; }
        public void setCloneTimeoutSeconds(int cloneTimeoutSeconds) { this.cloneTimeoutSeconds = cloneTimeoutSeconds; }
        public long getMaxRepoSizeBytes() { return maxRepoSizeBytes; }
        public void setMaxRepoSizeBytes(long maxRepoSizeBytes) { this.maxRepoSizeBytes = maxRepoSizeBytes; }
        public long getMaxZipSizeBytes() { return maxZipSizeBytes; }
        public void setMaxZipSizeBytes(long maxZipSizeBytes) { this.maxZipSizeBytes = maxZipSizeBytes; }
    }

    public static class Sandbox {
        private String mode = "process";
        private String javaImage = "devforge-sandbox-java21:1.0.0";
        private String pythonImage = "devforge-sandbox-python312:1.0.0";
        private int timeoutSeconds = 600;
        private String cpuLimit = "2";
        private String memoryLimit = "4g";
        private int pidsLimit = 256;
        private String mavenExecutable = "";
        private String byteBuddyAgentJar = "";
        private boolean enforceWorkspaceConfinement = false;
        private String runtime = "";
        private boolean allowBuildNetwork = true;

        public String getMode() { return mode; }
        public void setMode(String mode) { this.mode = mode; }
        public String getJavaImage() { return javaImage; }
        public void setJavaImage(String javaImage) { this.javaImage = javaImage; }
        public String getPythonImage() { return pythonImage; }
        public void setPythonImage(String pythonImage) { this.pythonImage = pythonImage; }
        public int getTimeoutSeconds() { return timeoutSeconds; }
        public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
        public String getCpuLimit() { return cpuLimit; }
        public void setCpuLimit(String cpuLimit) { this.cpuLimit = cpuLimit; }
        public String getMemoryLimit() { return memoryLimit; }
        public void setMemoryLimit(String memoryLimit) { this.memoryLimit = memoryLimit; }
        public int getPidsLimit() { return pidsLimit; }
        public void setPidsLimit(int pidsLimit) { this.pidsLimit = pidsLimit; }
        public String getMavenExecutable() { return mavenExecutable; }
        public void setMavenExecutable(String mavenExecutable) { this.mavenExecutable = mavenExecutable; }
        public String getByteBuddyAgentJar() { return byteBuddyAgentJar; }
        public void setByteBuddyAgentJar(String byteBuddyAgentJar) { this.byteBuddyAgentJar = byteBuddyAgentJar; }
        public boolean isEnforceWorkspaceConfinement() { return enforceWorkspaceConfinement; }
        public void setEnforceWorkspaceConfinement(boolean enforceWorkspaceConfinement) { this.enforceWorkspaceConfinement = enforceWorkspaceConfinement; }
        public String getRuntime() { return runtime; }
        public void setRuntime(String runtime) { this.runtime = runtime; }
        public boolean isAllowBuildNetwork() { return allowBuildNetwork; }
        public void setAllowBuildNetwork(boolean allowBuildNetwork) { this.allowBuildNetwork = allowBuildNetwork; }
    }

    public static class PythonWorker {
        private String baseUrl = "http://localhost:8090";
        private int timeoutSeconds = 60;
        private String sharedSecret = "";

        public String getBaseUrl() { return baseUrl; }
        public void setBaseUrl(String baseUrl) { this.baseUrl = baseUrl; }
        public int getTimeoutSeconds() { return timeoutSeconds; }
        public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
        public String getSharedSecret() { return sharedSecret; }
        public void setSharedSecret(String sharedSecret) { this.sharedSecret = sharedSecret; }
    }

    public static class Ai {
        private String provider = "xai";
        private List<String> allowedProviders = List.of("xai", "gemini", "mock");
        private String model = "";
        private String xaiModel = "";
        private String xaiApiKey = "";
        private String xaiBaseUrl = "https://api.x.ai/v1";
        private String geminiApiKey = "";
        private String geminiBaseUrl = "https://generativelanguage.googleapis.com";
        private double temperature = 0.1;
        private int maxContextChars = 16000;
        private BigDecimal defaultBudgetCapUsd = new BigDecimal("5.00");
        private int maxRetries = 3;
        private int timeoutSeconds = 60;

        public String getProvider() { return provider; }
        public void setProvider(String provider) { this.provider = provider; }
        public List<String> getAllowedProviders() { return allowedProviders; }
        public void setAllowedProviders(List<String> allowedProviders) { this.allowedProviders = allowedProviders; }
        public String getModel() { return model; }
        public void setModel(String model) { this.model = model; }
        public String getXaiModel() { return xaiModel; }
        public void setXaiModel(String xaiModel) { this.xaiModel = xaiModel; }
        public String getXaiApiKey() { return xaiApiKey; }
        public void setXaiApiKey(String xaiApiKey) { this.xaiApiKey = xaiApiKey; }
        public String getXaiBaseUrl() { return xaiBaseUrl; }
        public void setXaiBaseUrl(String xaiBaseUrl) { this.xaiBaseUrl = xaiBaseUrl; }
        public String getGeminiApiKey() { return geminiApiKey; }
        public void setGeminiApiKey(String geminiApiKey) { this.geminiApiKey = geminiApiKey; }
        public String getGeminiBaseUrl() { return geminiBaseUrl; }
        public void setGeminiBaseUrl(String geminiBaseUrl) { this.geminiBaseUrl = geminiBaseUrl; }

        public String resolveEffectiveModel() {
            String activeProvider = provider == null ? "xai" : provider.trim().toLowerCase();
            if ("xai".equals(activeProvider)) {
                if (xaiModel != null && !xaiModel.isBlank()) {
                    return xaiModel.trim();
                }
                return model == null ? "" : model.trim();
            }
            return model == null ? "" : model.trim();
        }
        public double getTemperature() { return temperature; }
        public void setTemperature(double temperature) { this.temperature = temperature; }
        public int getMaxContextChars() { return maxContextChars; }
        public void setMaxContextChars(int maxContextChars) { this.maxContextChars = maxContextChars; }
        public BigDecimal getDefaultBudgetCapUsd() { return defaultBudgetCapUsd; }
        public void setDefaultBudgetCapUsd(BigDecimal defaultBudgetCapUsd) { this.defaultBudgetCapUsd = defaultBudgetCapUsd; }
        public int getMaxRetries() { return maxRetries; }
        public void setMaxRetries(int maxRetries) { this.maxRetries = maxRetries; }
        public int getTimeoutSeconds() { return timeoutSeconds; }
        public void setTimeoutSeconds(int timeoutSeconds) { this.timeoutSeconds = timeoutSeconds; }
    }
}
