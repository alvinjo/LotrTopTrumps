import { defineConfig } from '@playwright/test'

const port = 8090

// Needs a built jar: see the README. Players have less time to reconnect so that test is quick.
export default defineConfig({
  testDir: 'e2e',
  fullyParallel: true,
  workers: 3,
  timeout: 45_000,
  use: { baseURL: `http://localhost:${port}`, channel: 'chrome', trace: 'retain-on-failure' },
  webServer: {
    command: `java -jar ../target/Lotr-1.0-SNAPSHOT.jar --server.port=${port}`
      + ' --toptrumps.timings.reconnect=4s'
      // Every test comes from the same address
      + ' --toptrumps.limits.creates-per-minute=1000 --toptrumps.limits.joins-per-minute=1000'
      + ' --toptrumps.limits.requests-per-minute=5000 --toptrumps.limits.connections-per-address=500',
    url: `http://localhost:${port}/api/decks`,
  },
})
