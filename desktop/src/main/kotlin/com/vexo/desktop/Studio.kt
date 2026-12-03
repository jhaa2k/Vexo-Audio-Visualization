package com.vexo.desktop

import com.vexo.studio.data.NativeVexCodec
import com.vexo.studio.engine.scene.SceneGraph
import com.vexo.studio.model.*
import java.awt.*
import java.awt.image.BufferedImage
import java.io.File
import java.net.URI
import java.nio.file.Files
import javax.swing.*
import javax.swing.filechooser.FileNameExtensionFilter
import kotlin.math.roundToInt

fun main(args: Array<String>) {
    if (args.firstOrNull() == "--export") {
        require(args.size == 4) { "Usage: Vexo --export <project.vex> <audio> <output.mp4>" }
        val project = readProject(File(args[1]))
        validateScene(project)
        Track.load(File(args[2])).use { exportVideo(project, it, File(args[3])) {} }
        return
    }
    SwingUtilities.invokeLater {
        UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName())
        Studio().isVisible = true
    }
}

private fun readProject(file: File): VexoProject {
    require(file.length() <= NativeVexCodec.MAX_JSON_BYTES) { "Project JSON is too large." }
    return NativeVexCodec.decode(file.readText())
}

private fun validateScene(project: VexoProject) {
    require(!SceneGraph.resolveOutput(project, 0).hasCycle) { "Final Composition contains a circular reference." }
    require(SceneGraph.missingReferences(project).isEmpty()) { "Final Composition contains a missing composition reference." }
}

private class Studio : JFrame("Vexo Studio") {
    private var project = VexoTemplates.monochromeStudio()
    private var track: Track? = null
    private var analysis = Analysis(project)
    private var renderer = ScenePreview(project)
    private var busy = false
    private var updatingSeek = false
    private var edited = false
    private var frame: BufferedImage? = null
    private val status = JLabel("Open an audio file to begin.")
    private val seek = JSlider(0, 1000, 0)
    private val clock = JLabel("0:00 / 0:00")
    private val play = JButton("Play")
    private val model = DefaultListModel<LayerNode>()
    private val layers = JList(model)
    private val compositions = JComboBox<CompositionNode>()
    private val preview = object : JPanel() {
        init {
            preferredSize = Dimension(760, 470)
            background = Color(23, 24, 28)
        }

        override fun paintComponent(graphics: Graphics) {
            super.paintComponent(graphics)
            val image = frame ?: return
            val scale = minOf(width.toDouble() / image.width, height.toDouble() / image.height)
            val w = (image.width * scale).roundToInt()
            val h = (image.height * scale).roundToInt()
            graphics.drawImage(image, (width - w) / 2, (height - h) / 2, w, h, null)
        }
    }

    init {
        defaultCloseOperation = DO_NOTHING_ON_CLOSE
        addWindowListener(object : java.awt.event.WindowAdapter() {
            override fun windowClosing(event: java.awt.event.WindowEvent) {
                if (!busy && canReplace()) {
                    timer.stop()
                    track?.close()
                    dispose()
                }
            }
        })
        minimumSize = Dimension(850, 550)
        val toolbar = JToolBar().apply {
            isFloatable = false
            action("Open audio") { choose("Audio", "mp3", "wav", "flac", "m4a", "ogg", "aac")?.let(::loadAudio) }
            action("Open project") {
                if (canReplace()) choose("Vexo project", "vex", "json")?.let { file ->
                    val next = readProject(file)
                    validateScene(next)
                    replace(next)
                    val audio = next.audioUri?.let { runCatching { File(URI(it)) }.getOrNull() }
                    if (audio?.isFile == true) loadAudio(audio, markEdited = false)
                }
            }
            action("Save project") { saveProject() }
            action("Template") {
                if (canReplace()) {
                    val templates = VexoTemplates.allTemplates().associateBy { it.name }
                    val name = JOptionPane.showInputDialog(this@Studio, "Choose a template", "Templates",
                        JOptionPane.PLAIN_MESSAGE, null, templates.keys.toTypedArray(), project.name) as? String
                    templates[name]?.let { replace(it.copy(audioUri = track?.file?.toURI()?.toString()), keepAudio = true) }
                }
            }
            action("Canvas") { editCanvas() }
            action("Export MP4") { export() }
        }
        add(toolbar, BorderLayout.NORTH)

        compositions.renderer = object : DefaultListCellRenderer() {
            override fun getListCellRendererComponent(list: JList<*>?, value: Any?, index: Int,
                selected: Boolean, focused: Boolean): Component =
                super.getListCellRendererComponent(list, (value as? CompositionNode)?.name, index, selected, focused)
        }
        compositions.addActionListener { refreshLayers() }
        layers.selectionMode = ListSelectionModel.SINGLE_SELECTION
        layers.cellRenderer = object : DefaultListCellRenderer() {
            override fun getListCellRendererComponent(list: JList<*>?, value: Any?, index: Int,
                selected: Boolean, focused: Boolean): Component {
                val layer = value as? LayerNode
                val label = layer?.let { "${it.common.name}${if (it.common.visible) "" else " (hidden)"}" }
                return super.getListCellRendererComponent(list, label, index, selected, focused)
            }
        }
        layers.addMouseListener(object : java.awt.event.MouseAdapter() {
            override fun mouseClicked(event: java.awt.event.MouseEvent) {
                if (event.clickCount == 2 && !busy && layers.locationToIndex(event.point) >= 0) safe { editLayer() }
            }
        })
        val layerTools = JPanel(GridLayout(0, 2, 4, 4)).apply {
            action("Add layer") { addLayer() }
            action("Edit layer") { editLayer() }
            action("Move up") { moveLayer(-1) }
            action("Move down") { moveLayer(1) }
            action("Hide / show") { changeLayer { it.copy(common = it.common.copy(visible = !it.common.visible)) } }
            action("Remove") {
                val layer = layers.selectedValue
                if (layer != null && JOptionPane.showConfirmDialog(this@Studio, "Remove ${layer.common.name}?",
                        "Remove layer", JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION) changeLayer { null }
            }
        }
        val side = JPanel(BorderLayout(0, 6)).apply {
            border = BorderFactory.createEmptyBorder(8, 8, 8, 8)
            preferredSize = Dimension(260, 470)
            add(compositions, BorderLayout.NORTH)
            add(JScrollPane(layers), BorderLayout.CENTER)
            add(layerTools, BorderLayout.SOUTH)
        }
        add(JSplitPane(JSplitPane.HORIZONTAL_SPLIT, side, preview).apply { resizeWeight = 0.0 }, BorderLayout.CENTER)
        play.addActionListener { if (!busy) safe { track?.toggle() } }
        seek.addChangeListener {
            if (!updatingSeek && !seek.valueIsAdjusting && !busy) {
                track?.let { it.position = it.duration * seek.value / 1000 }
            }
        }
        add(JPanel(BorderLayout()).apply {
            border = BorderFactory.createEmptyBorder(4, 9, 7, 9)
            add(JPanel(BorderLayout(8, 0)).apply {
                add(play, BorderLayout.WEST)
                add(seek, BorderLayout.CENTER)
                add(clock, BorderLayout.EAST)
            }, BorderLayout.NORTH)
            add(status, BorderLayout.SOUTH)
        }, BorderLayout.SOUTH)
        rebuildCompositions(0)
        pack()
        setLocationRelativeTo(null)
    }

    private val timer = Timer(33) { updatePreview() }.apply { start() }

    private fun updatePreview() {
        val audio = track
        val position = audio?.position ?: 0
        val duration = audio?.duration ?: 0
        val playing = audio?.playing == true
        play.isEnabled = audio != null && !busy
        seek.isEnabled = audio != null && !busy
        play.text = if (playing) "Pause" else "Play"
        clock.text = "${formatTime(position)} / ${formatTime(duration)}"
        if (!seek.valueIsAdjusting) {
            updatingSeek = true
            seek.value = if (duration > 0) (position * 1000 / duration).toInt() else 0
            updatingSeek = false
        }
        val ratio = project.canvas.aspectRatio
        val scale = minOf(900.0 / ratio.widthRatio, 640.0 / ratio.heightRatio)
        val width = (ratio.widthRatio * scale).roundToInt()
        val height = (ratio.heightRatio * scale).roundToInt()
        if (frame == null || frame?.width != width || frame?.height != height)
            frame = BufferedImage(width, height, BufferedImage.TYPE_INT_RGB)
        analysis.sample(audio, position, 33f, playing)
        renderer.render(checkNotNull(frame), analysis.snapshots, position, duration, audio?.file?.nameWithoutExtension ?: project.name, playing)
        preview.repaint()
    }

    private fun replace(next: VexoProject, keepAudio: Boolean = false) {
        if (!keepAudio) {
            track?.close()
            track = null
        }
        val index = (compositions.selectedItem as? CompositionNode)?.index ?: 0
        setProject(next, modified = false)
        rebuildCompositions(index)
        status.text = next.name
    }

    private fun setProject(next: VexoProject, modified: Boolean = true) {
        project = next
        renderer = ScenePreview(next)
        analysis = Analysis(next)
        edited = modified
        title = "Vexo Studio — ${next.name}${if (edited) " *" else ""}"
    }

    private fun rebuildCompositions(index: Int) {
        compositions.model = DefaultComboBoxModel(project.compositions.toTypedArray())
        compositions.selectedItem = project.compositions.firstOrNull { it.index == index } ?: project.compositions.first()
        refreshLayers()
    }

    private fun selectedComposition(): CompositionNode? {
        val index = (compositions.selectedItem as? CompositionNode)?.index
        return project.compositions.firstOrNull { it.index == index }
    }

    private fun refreshLayers() {
        model.clear()
        selectedComposition()?.layers?.forEach(model::addElement)
    }

    private fun updateLayers(replacement: List<LayerNode>, selected: Int) {
        val comp = selectedComposition() ?: return
        val next = project.copy(compositions = project.compositions.map {
            if (it.index == comp.index) it.copy(layers = replacement) else it
        })
        validateScene(next)
        setProject(next)
        refreshLayers()
        if (selected in replacement.indices) layers.selectedIndex = selected
    }

    private fun changeLayer(update: (LayerNode) -> LayerNode?) {
        val comp = selectedComposition() ?: return
        val index = layers.selectedIndex
        val layer = comp.layers.getOrNull(index) ?: return
        val next = comp.layers.toMutableList()
        val changed = update(layer)
        if (changed == null) next.removeAt(index) else next[index] = changed
        updateLayers(next, index.coerceAtMost(next.lastIndex))
    }

    private fun moveLayer(delta: Int) {
        val list = selectedComposition()?.layers?.toMutableList() ?: return
        val index = layers.selectedIndex
        val target = index + delta
        if (index !in list.indices || target !in list.indices) return
        val layer = list.removeAt(index)
        list.add(target, layer)
        updateLayers(list, target)
    }

    private fun addLayer() {
        val comp = selectedComposition() ?: return
        val types = arrayOf("Spectrum", "Text", "Shape", "Particles", "Image")
        val selection = JOptionPane.showInputDialog(this, "Layer type", "Add layer", JOptionPane.PLAIN_MESSAGE,
            null, types, types.first()) as? String ?: return
        val (type, config) = when (selection) {
            "Spectrum" -> LayerType.BARS to LayerConfig.Bars(audioProviderIndex = project.audioProviders.first().index)
            "Text" -> LayerType.TEXT to LayerConfig.Text()
            "Shape" -> LayerType.SHAPE to LayerConfig.Shape()
            "Particles" -> LayerType.PARTICLES to LayerConfig.Particles()
            else -> {
                val image = choose("Image", "png", "jpg", "jpeg", "gif", "bmp") ?: return
                LayerType.IMAGE to LayerConfig.Image(ImageSourceType.IMPORTED, customUri = image.toURI().toString())
            }
        }
        updateLayers(comp.layers + LayerNode(type, LayerCommon(name = selection), config), comp.layers.size)
    }

    private fun editLayer() {
        val layer = layers.selectedValue ?: return
        val common = layer.common
        val name = JTextField(common.name)
        val x = JTextField(common.posX.toString())
        val y = JTextField(common.posY.toString())
        val scaleX = JTextField(common.scaleX.toString())
        val scaleY = JTextField(common.scaleY.toString())
        val rotation = JTextField(common.rotationDeg.toString())
        val opacity = JTextField(common.opacity.toString())
        val start = JTextField(common.timing.startMs.toString())
        val end = JTextField(common.timing.endMs.toString())
        val fields = mutableListOf<Pair<String, Component>>(
            "Name" to name, "X position (0–1)" to x, "Y position (0–1)" to y, "X scale" to scaleX,
            "Y scale" to scaleY, "Rotation (degrees)" to rotation, "Opacity (0–1)" to opacity,
            "Start (ms)" to start, "End (ms, 0 = full track)" to end
        )
        val extra = when (val config = layer.config) {
            is LayerConfig.Text -> {
                val content = JTextArea(config.text, 3, 15)
                fields.add("Text" to JScrollPane(content))
                val apply: () -> LayerConfig = { config.copy(text = content.text) }
                apply
            }
            is LayerConfig.Bars -> {
                val path = JComboBox(BarsShapePath.entries.toTypedArray()).apply { selectedItem = config.shapePath }
                val gain = JTextField(config.heightScale.toString())
                fields.add("Spectrum path" to path)
                fields.add("Height gain" to gain)
                val apply: () -> LayerConfig = { config.copy(shapePath = path.selectedItem as BarsShapePath, heightScale = number(gain, -10f, 10f)) }
                apply
            }
            is LayerConfig.Particles -> {
                val count = JTextField(config.countLimit.toString())
                val speed = JTextField(config.speed.toString())
                fields.add("Particle count" to count)
                fields.add("Particle speed" to speed)
                val apply: () -> LayerConfig = { config.copy(countLimit = number(count, 0f, 3000f).roundToInt(), speed = number(speed, 0f, 2000f)) }
                apply
            }
            is LayerConfig.Image -> {
                val source = JTextField(config.customUri.orEmpty()).apply { isEditable = false }
                val browse = JButton("Choose local image…").apply {
                    addActionListener {
                        choose("Image", "png", "jpg", "jpeg", "gif", "bmp")?.let {
                            source.text = it.toURI().toString()
                        }
                    }
                }
                fields.add("Image file" to JPanel(BorderLayout(4, 0)).apply {
                    add(source, BorderLayout.CENTER)
                    add(browse, BorderLayout.EAST)
                })
                val apply: () -> LayerConfig = {
                    if (source.text == config.customUri.orEmpty()) config
                    else config.copy(sourceType = ImageSourceType.IMPORTED, customUri = source.text)
                }
                apply
            }
            else -> ({ layer.config })
        }
        if (!confirm("Edit layer", fields)) return
        val startMs = start.text.toLong().also { require(it >= 0) { "Start must be at least zero." } }
        val endMs = end.text.toLong().also { require(it == 0L || it > startMs) { "End must follow start." } }
        changeLayer {
            it.copy(common = common.copy(name = name.text.trim().ifEmpty { common.name },
                posX = number(x, -2f, 3f), posY = number(y, -2f, 3f), scaleX = number(scaleX, .01f, 8f),
                scaleY = number(scaleY, .01f, 8f), rotationDeg = number(rotation, -3600f, 3600f),
                opacity = number(opacity, 0f, 1f), timing = common.timing.copy(startMs = startMs, endMs = endMs)),
                config = extra())
        }
    }

    private fun editCanvas() {
        val ratio = JComboBox(AspectRatioPreset.entries.toTypedArray()).apply { selectedItem = project.canvas.aspectRatio }
        val color = JTextField("#%06X".format(project.canvas.backgroundColorArgb and 0xffffff))
        if (!confirm("Canvas", listOf("Aspect ratio" to ratio, "Background color" to color))) return
        val selected = ratio.selectedItem as AspectRatioPreset
        val rgb = Color.decode(color.text).rgb
        setProject(project.copy(canvas = project.canvas.copy(aspectRatio = selected, backgroundColorArgb = rgb),
            exportSettings = project.exportSettings.copy(aspectRatio = selected)))
    }

    private fun number(field: JTextField, min: Float, max: Float): Float =
        field.text.toFloatOrNull()?.takeIf { it in min..max }
            ?: error("Enter a value between $min and $max.")

    private fun confirm(title: String, fields: List<Pair<String, Component>>): Boolean {
        val form = JPanel(GridLayout(0, 2, 8, 5))
        fields.forEach { (label, field) ->
            form.add(JLabel(label))
            form.add(field)
        }
        return JOptionPane.showConfirmDialog(this, form, title, JOptionPane.OK_CANCEL_OPTION) == JOptionPane.OK_OPTION
    }

    private fun canReplace(): Boolean = !edited || JOptionPane.showConfirmDialog(
        this, "Discard unsaved project edits?", "Unsaved edits", JOptionPane.OK_CANCEL_OPTION
    ) == JOptionPane.OK_OPTION

    private fun saveProject() {
        val file = choose("Vexo project", "vex", save = true) ?: return
        val temporary = Files.createTempFile(file.absoluteFile.parentFile.toPath(), "vexo-", ".tmp")
        try {
            Files.writeString(temporary, NativeVexCodec.encode(project))
            Files.move(temporary, file.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
        } finally {
            Files.deleteIfExists(temporary)
        }
        edited = false
        title = "Vexo Studio — ${project.name}"
        status.text = "Saved ${file.name}"
    }

    private fun export() {
        val audio = track ?: error("Open an audio file before exporting.")
        val settings = project.exportSettings
        val resolution = JComboBox(VideoResolution.entries.toTypedArray()).apply { selectedItem = settings.resolution }
        val fps = JSpinner(SpinnerNumberModel(settings.fps.coerceIn(15, 60), 15, 60, 1))
        if (!confirm("Export MP4", listOf("Resolution" to resolution, "Frames per second" to fps))) return
        val file = choose("MP4 video", "mp4", save = true) ?: return
        val snapshot = project.copy(exportSettings = settings.copy(resolution = resolution.selectedItem as VideoResolution, fps = fps.value as Int))
        background("Exporting…", {
            exportVideo(snapshot, audio, file) { progress ->
                SwingUtilities.invokeLater { status.text = "Exporting… $progress%" }
            }
        }) { status.text = "Exported ${file.name}" }
    }

    private fun loadAudio(file: File, markEdited: Boolean = true) {
        background("Opening ${file.name}…", { Track.load(file) }) {
            track?.close()
            track = it
            setProject(project.copy(audioUri = file.toURI().toString()), modified = markEdited || edited)
            status.text = file.name
        }
    }

    private fun <T> background(message: String, operation: () -> T, done: (T) -> Unit) {
        busy = true
        status.text = message
        object : SwingWorker<T, Void>() {
            override fun doInBackground(): T = operation()

            override fun done() {
                busy = false
                safe { done(get()) }
            }
        }.execute()
    }

    private fun choose(description: String, vararg extensions: String, save: Boolean = false): File? {
        val dialog = JFileChooser().apply { fileFilter = FileNameExtensionFilter(description, *extensions) }
        val result = if (save) dialog.showSaveDialog(this) else dialog.showOpenDialog(this)
        if (result != JFileChooser.APPROVE_OPTION) return null
        var file = dialog.selectedFile
        if (save && extensions.none { file.extension.equals(it, ignoreCase = true) })
            file = File(file.parentFile, "${file.name}.${extensions.first()}")
        if (save && file.exists() && JOptionPane.showConfirmDialog(this, "Replace ${file.name}?", "Replace file",
                JOptionPane.OK_CANCEL_OPTION) != JOptionPane.OK_OPTION) return null
        return file
    }

    private fun Container.action(label: String, perform: () -> Unit) {
        add(JButton(label).apply {
            addActionListener { if (!busy) safe(perform) }
        })
    }

    private fun safe(operation: () -> Unit) {
        try {
            operation()
        } catch (error: Exception) {
            val problem = if (error is java.util.concurrent.ExecutionException) error.cause ?: error else error
            val message = problem.message ?: "Operation failed."
            status.text = "Operation failed."
            JOptionPane.showMessageDialog(this, message, "Vexo Studio", JOptionPane.ERROR_MESSAGE)
        }
    }
}
