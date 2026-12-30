export default {
  updated: "2026-12-30",
  title: "Contador de calorías con IA gratis, sin anuncios ni cuenta",
  description: "Cuenta calorías con una foto, tu voz, un texto o el código de barras. Fud AI es gratis y de código abierto, sin anuncios, para iPhone, Android, Mac y Windows.",
  heading: "Contador de calorías con IA gratis",
  lead: "**Fud AI** es un contador de calorías con IA gratis para iPhone, iPad, Android, Mac y Windows. Toma una foto de tu comida, escanea un código de barras, di lo que comiste o escríbelo, y revisa los datos antes de guardar. La app es de código abierto, no tiene anuncios y no te pide crear una cuenta de Fud AI.",
  facts: "Gratis con tu propia clave · Código abierto · Actualizado el 30 de diciembre de 2026",
  skip: "Ir al contenido",
  appStoreLabel: "Descárgalo en el",
  playLabel: "Disponible en",
  imageAlt: "Fud AI: “Just say what you ate” (solo di lo que comiste). Brulee, un personaje rosa con forma de helado, dice que una tostada con huevo y un latte suman 454 calorías, encima de fotos recortadas de un ramen, una tostada, un latte y una manzana.",
  receipt: {
    label: "Lo que cobra Fud AI por la app principal",
    rows: [["Registro manual", "Gratis"], ["Códigos de barras", "Gratis"], ["Usar tu propia clave de IA", "Gratis*"], ["Coach, ejercicio y widgets", "Gratis"], ["Anuncios", "Ninguno"]],
    total: ["Nos debes", "Nada"],
    foot: "*Tu proveedor de IA puede cobrarte, aunque varios tienen opciones gratuitas.",
  },
  sections: [
    { title: "¿Hay un contador de calorías con IA gratis? Sí", blocks: [
      "Con la opción **Trae tu propia clave** (BYOK), eliges un proveedor de IA y pegas su clave API en Fud AI. Fud AI no cobra nada por eso ni limita cuántas veces la usas. El proveedor sí tiene sus propios límites y puede cobrarte, así que consúltalos antes.",
      { list: [
        "**Google Gemini** tiene un nivel gratuito para ciertos modelos, cuentas y regiones, y no necesitas tarjeta de crédito para crear la clave. Mira [cómo obtener una clave API de Gemini gratis](/guides/gemini-api-key) (en inglés).",
        "**OpenRouter** ofrece modelos gratuitos con límites de uso.",
        "**En tu Mac o PC:** ejecuta un modelo con Ollama.",
        "**En tu teléfono:** si es compatible, usa un modelo que se ejecuta en el propio dispositivo.",
        "**Sin IA:** los códigos de barras, la entrada manual y las comidas guardadas funcionan sin clave.",
      ] },
    ] },
    { title: "3 escaneos de IA gratis, sin configurar nada", sun: true, blocks: [
      "¿Prefieres probar primero? Si no tienes un plan, las apps para iPhone, iPad y Android te dan 3 escaneos de IA gratis, una sola vez, para fotos y texto, mientras dure el cupo gratuito compartido de ese día. Después puedes seguir gratis con tu propia clave o elegir **Plus**, un plan de pago opcional en el que Fud AI ejecuta la IA por ti. Plus no tiene prueba gratis.",
    ] },
    { title: "Cuenta calorías con una foto, tu voz o un código de barras", shot: { file: "food", alt: "Registro de un bol de yogur con su foto, calorías, macros y porción" }, blocks: [
      { list: [
        "**Foto:** toma o elige fotos de tu comida y añade una nota, como “media porción” o “cocinado con aceite de oliva”. Con tu propia clave puedes enviar hasta 10 fotos a la vez (algunos modelos aceptan menos); con los escaneos gratis, hasta 3.",
        "**Código de barras:** escanea un producto envasado y obtén sus valores nutricionales de Open Food Facts, una base de datos pública de productos. No hace falta clave.",
        "**Voz o texto:** di o escribe “un plato de lentejas con arroz, ensalada y una naranja”.",
        "**Entrada manual:** escribe las calorías y los macros que ya conoces, o reutiliza una comida guardada.",
      ] },
      "Cada estimación de la IA se abre primero en **Revisar alimento**. Ahí puedes cambiar el nombre, los gramos, las calorías y los nutrientes. Una foto no muestra cuánto aceite había en la sartén, así que conviene revisar el resultado.",
    ] },
    { title: "Configura tu propia clave de IA", blocks: [
      ["Instala Fud AI desde el App Store o Google Play.", "Crea una clave con tu proveedor, por ejemplo [una gratuita de Google Gemini](/guides/gemini-api-key) (guía en inglés).", "En **Ajustes → Acceso a IA**, pon **Modo de IA** en **BYOK** (tu propia clave).", "En **Ajustes → Modelos de IA**, elige el proveedor y el modelo, y pega la clave.", "Registra una comida de prueba y compruébala en **Revisar alimento**."],
    ] },
    { title: "Más que contar calorías", shot: { file: "progress", alt: "Pantalla Progreso con un gráfico de peso, la línea del objetivo y una previsión" }, blocks: [
      "Todo esto viene en la app gratuita para el teléfono:",
      { list: [
        "Proteína, carbohidratos, grasa y más de 30 nutrientes adicionales, cuando hay datos",
        "Objetivos personalizados de calorías y macros, calculados con fórmulas publicadas",
        "Peso, grasa corporal, agua y un temporizador de ayuno opcional",
        "Un diario de entrenamiento con 877 ejercicios",
        "Coach, un chat con IA que responde a partir de tu propio registro (necesita una IA, por ejemplo, con tu propia clave)",
        "Widgets, app para Apple Watch y sincronización opcional con Apple Health o Health Connect",
      ] },
    ] },
    { title: "Tu diario se queda en tu dispositivo", blocks: [
      "No hay que iniciar sesión en Fud AI, y Fud AI no guarda ninguna copia de tu diario en la nube, salvo que conectes ChatGPT en los ajustes. En ese caso, nuestro servidor guarda una copia cifrada de tus comidas, agua y objetivos de los últimos 90 días. Con tu propia clave, las solicitudes van directamente de tu teléfono al proveedor que elegiste. Las claves se guardan en el llavero de iOS o en un almacenamiento protegido por Android Keystore.",
      "El código es público en [GitHub](https://github.com/apoorvdarshan/fud-ai), con licencia MIT, así que cualquiera puede revisarlo. Hay más detalles en la [política de privacidad](/privacy) (en inglés).",
    ] },
    { title: "También en Mac y Windows", blocks: [
      "Hay una [app gratuita para Mac y Windows](/download) (página en inglés). Funciona con tu propia IA, por sí sola o junto con el diario de tu teléfono. Por ahora solo está en inglés.",
      "En Linux, o si te gusta la terminal, instálala con `npm install -g fud-ai`. Después, `fud-ai web` la abre en el navegador y `fud-ai tui`, en la terminal.",
    ] },
  ],
  faqTitle: "Preguntas frecuentes",
  faqs: [
    ["¿Fud AI es gratis?", "Sí. Instalar Fud AI es gratis, no hay anuncios y no necesitas una cuenta. Usar tu propia clave API tampoco cuesta nada en Fud AI, aunque el proveedor de IA puede cobrarte por el uso."],
    ["¿Necesito una clave API para contar calorías con IA?", "No siempre. Los códigos de barras, la entrada manual y las comidas guardadas funcionan sin ella. Para las estimaciones con IA, usa tu propia clave o prueba los 3 escaneos gratis."],
    ["¿Son exactas las calorías de una foto?", "Son estimaciones, no mediciones. En una foto cuesta ver el aceite, las salsas y el tamaño de la porción. Añade una nota, pesa los alimentos cuando sea importante y corrige los datos en Revisar alimento antes de guardar."],
    ["¿Plus tiene prueba gratis?", "No. Sin un plan tienes 3 escaneos de IA gratis, una sola vez, mientras dure el cupo compartido del día. Plus es opcional, y Fud AI no cobra por usar tu propia clave."],
    ["¿La app está en español?", "Sí. Las apps para iPhone, iPad y Android están en 20 idiomas, incluido el español. La versión para Mac y Windows solo está en inglés por ahora."],
    ["¿En qué teléfonos funciona?", "En iPhone y iPad con iOS o iPadOS 17.6 o posterior, y en teléfonos con Android 8.0 o posterior."],
  ],
  more: {
    title: "Sigue leyendo",
    note: "Estas páginas están en inglés.",
    links: [
      "[Esta página en inglés](/free-ai-calorie-tracker), con más detalles sobre lo que es gratis",
      "[Obtener una clave API de Gemini gratis](/guides/gemini-api-key)",
      "[Fud AI para Mac y Windows](/download)",
      "[Escáner de comida con IA](/ai-food-scanner): foto, voz y código de barras",
      "[Contador de calorías de código abierto](/open-source-calorie-tracker)",
      "[Política de privacidad](/privacy) · [Términos](/terms)",
    ],
  },
  get: {
    title: "Empieza con tu próxima comida.",
    text: "Para iPhone y iPad con iOS o iPadOS 17.6 o posterior, y Android 8.0 o posterior. También para [Mac y Windows](/download).",
    star: "Dale una estrella a Fud AI en GitHub",
  },
};
