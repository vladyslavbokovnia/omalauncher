import re

def edit(path, old, new):
    s = open(path, encoding="utf-8").read()
    assert s.count(old) == 1, (path, old[:60], s.count(old))
    open(path, "w", encoding="utf-8").write(s.replace(old, new))

L = "owl/src/main/kotlin/dev/omalauncher/widgets/lang/"
edit(L + "Builtins.kt", '"sms" to 1..3)', '"sms" to 1..3, "speak" to 1..1, "speakStop" to 0..0)')
edit(L + "Schema.kt", '    mapOf("launcher(\\"lock\\")" to 30)', '    mapOf("launcher(\\"lock\\")" to 30) +\n        listOf("speak", "speakStop").associateWith { 31 }')
edit(L + "Compiler.kt", "const val LEVEL = 30", "const val LEVEL = 31")
edit(
    L + "Compiler.kt",
    '                if (call.name == "typeText") commands += "type into the Linux window you\'re typing in: " + ((args[0].const as? Str)?.v ?: "text built from widget values")\n',
    '                if (call.name == "typeText") commands += "type into the Linux window you\'re typing in: " + ((args[0].const as? Str)?.v ?: "text built from widget values")\n'
    '                if (call.name == "speak") commands += "read aloud: " + ((args[0].const as? Str)?.v ?: "text built from widget values")\n',
)

W = "app/src/main/kotlin/dev/omalauncher/widgets/runtime/WidgetInstance.kt"
edit(W, """    fun speech(
        owner: Any,
        word: String,
    ) {}
""", """    fun speech(
        owner: Any,
        word: String,
    ) {}

    fun speak(text: String) {}

    fun speakStop() {}
""")
edit(W, """        if (name == "sound") {
            args.firstOrNull().textOrNull()?.let { sound(it) }
            return
        }
""", """        if (name == "sound") {
            args.firstOrNull().textOrNull()?.let { sound(it) }
            return
        }
        if (name == "speak" || name == "speakStop") {
            if (inTrigger && !foreground()) return report("$name(...) in a trigger works only while the app or screen is open")
            return if (name == "speak") services.speak(args.firstOrNull().textOrNull().orEmpty()) else services.speakStop()
        }
""")

edit("app/src/main/kotlin/dev/omalauncher/widgets/WidgetServices.kt", """    override fun heard(owner: Any) = runtime.dictation.heard(owner)
""", """    override fun heard(owner: Any) = runtime.dictation.heard(owner)

    override fun speak(text: String) = runtime.speaker.speak(text)

    override fun speakStop() = runtime.speaker.stop()
""")

D = "app/src/main/assets/widgets/"
H = D + "docs/handlers.md"
s = open(H, encoding="utf-8").read()
i = s.index('| `sound("https://')
j = s.index("\n", i)
row = "\n| `speak(text)` | reads the text aloud with the phone's text-to-speech, as Voice reads the agent's replies: in the language and voice picked in Voice's settings, else the phone's. A new `speak` adds to what is being read; `speakStop()` stops it and drops the rest. In a trigger they work only while the app or screen is open, so nothing on the home screen talks on its own. `speak(\"Timer done\")` (owl 31) |"
open(H, "w", encoding="utf-8").write(s[:j] + row + s[j:])

V = D + "docs/versions.md"
s = open(V, encoding="utf-8").read().rstrip("\n")
open(V, "w", encoding="utf-8").write(s + "\n- **31**: `speak(text)` and `speakStop()`, which read text aloud\n")

edit(D + "README.md", "This launcher has 30.", "This launcher has 31.")

edit("owl/src/test/kotlin/dev/omalauncher/widgets/lang/LangTest.kt", "    @Test fun speechDictatesIntoASource() {", '''    @Test fun speakReadsTextAloud() {
        val src = "widget {\\n meta { owl: 31 }\\n Text { text: 1; onTap: speak(\\"hello\\") } }"
        val p = Compiler.compile(src)
        assertEquals("read aloud: hello", p.commands.first())
        val host = TestHost(p)
        (p.root.single() as WNode.Element).handlers["onTap"]!!.run(Env.root(host), listOf(Num(0.0), Num(0.0)))
        assertEquals(listOf("speak hello"), host.actions)
        assertTrue(compileError(src.replace("owl: 31", "owl: 30")).contains("needs owl 31"))
        Compiler.compile(src.replace("speak(\\"hello\\")", "speakStop()"))
        assertTrue(compileError(src.replace("speak(\\"hello\\")", "speak()")).isNotEmpty())
    }

    @Test fun speechDictatesIntoASource() {''')
