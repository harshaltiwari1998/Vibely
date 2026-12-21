import { Controller, Get, Header, ServiceUnavailableException } from "@nestjs/common";
import { PrismaService } from "../database/prisma.service";
import { RedisService } from "../cache/redis.service";

@Controller("health")
export class HealthController {
  constructor(
    private readonly prisma: PrismaService,
    private readonly redis: RedisService,
  ) {}

  @Get()
  @Header("Cache-Control", "no-store")
  async health() {
    let db = "ok";
    try {
      await this.prisma.$queryRaw`SELECT 1`;
    } catch {
      db = "down";
    }
    const redis = this.redis.isReady() ? "ok" : "unavailable";
    const payload = {
      status: db === "ok" ? "ok" : "degraded",
      db,
      redis,
      timestamp: new Date().toISOString(),
      uptime: process.uptime(),
      environment: process.env.NODE_ENV || "development",
    };
    if (db !== "ok") {
      throw new ServiceUnavailableException(payload);
    }
    return payload;
  }
}
