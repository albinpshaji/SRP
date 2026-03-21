# SRP Backend

## AI matching setup

The backend reads Gemini settings from environment variables through `src/main/resources/application.properties`.
You can use one shared Gemini project for all AI features, or override chatbot and requirement matching separately.

Example environment:

```bash
export AI_ENABLED=true
export AI_PROVIDER=gemini
export AI_API_KEY=your_gemini_api_key
export AI_MODEL=gemini-2.5-flash
export AI_TIMEOUT_MS=20000
```

You can also copy values from `.env.example` into your shell, IDE run configuration, or deployment secret manager.

Optional feature-specific overrides:

```bash
export AI_CHAT_API_KEY=your_chatbot_project_key
export AI_MATCHING_API_KEY=your_matching_project_key
```

If these are unset, both features fall back to the shared `AI_API_KEY`.

## Run locally

Start the backend from this directory:

```bash
./mvnw spring-boot:run
```

If Gemini is unavailable or the relevant Gemini key is missing, the AI matching endpoint falls back to deterministic ranking instead of failing the donation form.
