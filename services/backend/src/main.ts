import "reflect-metadata";
import { NestFactory } from "@nestjs/core";
import { ValidationPipe } from "@nestjs/common";
import { ConfigService } from "@nestjs/config";
import helmet from "helmet";
import { AppModule } from "./app.module";
import { AllExceptionsFilter } from "./common/filters/all-exceptions.filter";
import { TransformInterceptor } from "./common/interceptors/transform.interceptor";
import { createLogger } from "@vibely/shared";

const logger = createLogger("Bootstrap");

async function bootstrap(): Promise<void> {
  const app = await NestFactory.create(AppModule, { rawBody: true });

  app.use(helmet());
  app.setGlobalPrefix("api");
  app.useGlobalPipes(
    new ValidationPipe({ whitelist: true, transform: true, forbidNonWhitelisted: false }),
  );
  app.useGlobalFilters(new AllExceptionsFilter());
  app.useGlobalInterceptors(new TransformInterceptor());

  const configService = app.get(ConfigService);
  const env = configService.get<string>("app.env") || "development";
  const port = configService.get<number>("app.port") ?? 4000;
  const corsRaw = configService.get<string>("app.corsOrigin") || "";
  const webUrl = configService.get<string>("app.webUrl") || "";
  const adminUrl = configService.get<string>("app.adminUrl") || "";

  const allowedOrigins = corsRaw
    .split(",")
    .map((s) => s.trim())
    .filter((s) => s && s !== "*");

  if (allowedOrigins.length === 0 && env === "production") {
    allowedOrigins.push(...[webUrl, adminUrl].filter(Boolean));
  }

  app.enableCors({
    origin: allowedOrigins.length > 0 ? allowedOrigins : env !== "production",
    credentials: true,
    methods: ["GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"],
    allowedHeaders: ["Content-Type", "Authorization", "X-Request-ID"],
  });

  await app.listen(port, "0.0.0.0");
  logger.info(`Vibely backend listening on 0.0.0.0:${port}`, { port, env });
}

bootstrap().catch((error) => {
  logger.error("Failed to start backend", {
    error: error instanceof Error ? error.message : "unknown",
  });
  process.exit(1);
});
