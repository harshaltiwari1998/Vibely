import { PrismaClient } from "@prisma/client";

const prisma = new PrismaClient();

async function main() {
  console.log("Seeding database...");

  const gift1 = await prisma.gift.upsert({
    where: { id: "gift-1" },
    update: {},
    create: { id: "gift-1", name: "Heart", iconUrl: "/gifts/heart.png", coinCost: 10, active: true },
  });

  const gift2 = await prisma.gift.upsert({
    where: { id: "gift-2" },
    update: {},
    create: { id: "gift-2", name: "Star", iconUrl: "/gifts/star.png", coinCost: 25, active: true },
  });

  const gift3 = await prisma.gift.upsert({
    where: { id: "gift-3" },
    update: {},
    create: { id: "gift-3", name: "Crown", iconUrl: "/gifts/crown.png", coinCost: 100, active: true },
  });

  const packages = [
    { id: "pkg-1", name: "18,480 Diamonds", coins: 18480, price: 270, playProductId: "coins_18480", sortOrder: 1 },
    { id: "pkg-2", name: "38,640 Diamonds", coins: 38640, price: 540, playProductId: "coins_38640", sortOrder: 2 },
    { id: "pkg-3", name: "70,000 Diamonds", coins: 70000, price: 900, playProductId: "coins_70000", sortOrder: 3 },
    { id: "pkg-4", name: "193,200 Diamonds", coins: 193200, price: 2700, playProductId: "coins_193200", sortOrder: 4 },
    { id: "pkg-5", name: "386,400 Diamonds", coins: 386400, price: 5400, playProductId: "coins_386400", sortOrder: 5 },
    { id: "pkg-6", name: "616,000 Diamonds", coins: 616000, price: 9000, playProductId: "coins_616000", sortOrder: 6 },
  ];

  for (const pkg of packages) {
    await prisma.coinPackage.upsert({
      where: { playProductId: pkg.playProductId },
      update: { name: pkg.name, coins: pkg.coins, price: pkg.price, currency: "INR", active: true, sortOrder: pkg.sortOrder },
      create: { ...pkg, currency: "INR", active: true },
    });
  }

  console.log("Seed completed:", { gifts: [gift1, gift2, gift3] });
}

main()
  .catch((e) => {
    console.error("Seed failed:", e);
    process.exit(1);
  })
  .finally(async () => {
    await prisma.$disconnect();
  });
