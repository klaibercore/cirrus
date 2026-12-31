// Run from the repository root with Playwright and Chromium available. See docs/screenshots.
const { chromium } = require('playwright')
const { resolve } = require('node:path')

async function render() {
  const browser = await chromium.launch({
    executablePath: process.env.CHROMIUM_BIN || undefined,
    chromiumSandbox: true,
  })
  try {
    for (const [path, width, height, store] of [
      ['docs/artwork/cirrus.jpg', 1920, 768, false],
      ['.github/social-preview.jpg', 1280, 640, false],
      ['fastlane/metadata/android/en-US/images/featureGraphic.png', 1024, 500, true],
    ]) {
      const page = await browser.newPage({ viewport: { width, height } })
      // Serve only the local artwork and font.
      const inputs = new Map([
        ['/docs/artwork/banner.html', 'banner.html'],
        ['/docs/artwork/blue-hour.webp', 'blue-hour.webp'],
        ['/docs/artwork/mark.svg', 'mark.svg'],
        ['/app/src/main/res/font/nunito_variable.ttf', '../../app/src/main/res/font/nunito_variable.ttf'],
      ])
      await page.route('**/*', route => {
        const file = inputs.get(new URL(route.request().url()).pathname)
        return file ? route.fulfill({ path: resolve(__dirname, file) }) : route.abort()
      })
      await page.goto('http://localhost/docs/artwork/banner.html')
      await page.evaluate(async (store) => {
        document.body.classList.toggle('store', store)
        await document.fonts.ready
        await document.querySelector('img').decode()
        if (!document.fonts.check('775 128px Nunito')) throw new Error('Nunito failed to load')
      }, store)
      await page.screenshot({ path, ...(store ? {} : { quality: 95 }) })
      await page.close()
    }
  } finally {
    await browser.close()
  }
}

render().catch(error => {
  console.error(error)
  process.exitCode = 1
})
