package bot.charlies.androiddesign.preview.render

import app.cash.paparazzi.PaparazziSdk
import bot.charlies.androiddesign.preview.domain.bootstrap.BootstrapMeta

/** Shared layoutlib [PaparazziSdk] instance across `:render` in-process unit tests. */
internal object TestLayoutlibSdk {
  val sdk: PaparazziSdk by lazy { LayoutlibEnvironment.open(BootstrapMeta.locate()) }
}
