package eu.fliegendewurst.triliumdroid

import android.graphics.Color
import android.util.Log
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import eu.fliegendewurst.triliumdroid.data.Branch
import eu.fliegendewurst.triliumdroid.data.NoteId
import eu.fliegendewurst.triliumdroid.database.Notes
import eu.fliegendewurst.triliumdroid.databinding.ItemTreeNoteBinding
import eu.fliegendewurst.triliumdroid.service.Icon
import kotlinx.coroutines.runBlocking
import java.util.concurrent.ConcurrentHashMap


/**
 * Adapter for the note tree view.
 *
 * @param onClick        invoked when a row's label is tapped (open the note)
 * @param onLongClick    invoked on long-press of a row's label
 * @param onToggleExpand invoked when the expand/collapse chevron of a folder is tapped
 */
class TreeItemAdapter(
	private val onClick: (Branch) -> Unit,
	private val onLongClick: (Branch) -> Unit,
	// no-op default so call sites that don't manage a live tree (e.g. the
	// jump-to-note / select-note dialogs) keep compiling with two arguments
	private val onToggleExpand: (Branch) -> Unit = {},
) :
	ListAdapter<Pair<Branch, Int>, TreeItemAdapter.TreeItemViewHolder>(TreeItemDiffCallback) {
	companion object {
		private const val TAG = "TreeItemAdapter"

		// per-depth indentation, in dp
		private const val INDENT_DP = 16
	}

	private var selectedNote: NoteId? = null

	private val branchPosition: MutableMap<NoteId, MutableSet<Int>> = ConcurrentHashMap()

	private var scrollToNote: NoteId? = null
	private var scrollToBranch: Branch? = null
	private var scrollCallback: ((Int) -> Unit)? = null

	fun getBranchPosition(noteId: NoteId): Set<Int>? = branchPosition[noteId]

	override fun submitList(list: List<Pair<Branch, Int>>?) {
		branchPosition.clear()
		for ((i, pair) in list.orEmpty().withIndex()) {
			val it = branchPosition[pair.first.note]
			if (it != null) {
				it.add(i)
			} else {
				branchPosition[pair.first.note] = mutableSetOf<Int>(i)
			}
			pair.first.cachedTreeIndex = i
		}
		super.submitList(list)
		if (scrollToNote != null) {
			val pos = getBranchPosition(scrollToNote!!)?.first()
			scrollToNote = null
			Log.d(TAG, "(delayed) scrolling to $pos")
			if (pos == null) {
				scrollCallback = null
				return
			}
			scrollCallback?.invoke(pos)
			scrollCallback = null
		} else if (scrollToBranch != null) {
			val pos = scrollToBranch!!.cachedTreeIndex
			scrollToBranch = null
			Log.d(TAG, "(delayed) scrolling to $pos")
			if (pos == null) {
				scrollCallback = null
				return
			}
			scrollCallback?.invoke(pos)
			scrollCallback = null
		}
	}

	fun select(noteId: NoteId, scroll: Boolean = false, callbackPosition: ((Int) -> Unit)? = null) {
		val prev = selectedNote
		selectedNote = noteId
		if (prev != null) {
			val idx = branchPosition[prev]
			idx?.forEach { notifyItemChanged(it) }
		}
		branchPosition[noteId]?.forEach { notifyItemChanged(it) }

		if (scroll) {
			val pos = getBranchPosition(noteId)?.first()
			Log.d(TAG, "scrolling to $pos")
			if (pos == null) {
				Log.e(TAG, "trying to scroll to note with null cachedTreeIndex: $noteId")
				scrollToNote = noteId
				scrollToBranch = null
				scrollCallback = callbackPosition
				return
			}
			callbackPosition?.invoke(pos)
		}
	}

	fun scrollTo(branch: Branch, callbackPosition: (Int) -> Unit) {
		val pos = branch.cachedTreeIndex
		Log.d(TAG, "scrolling to $pos")
		if (pos == null) {
			Log.e(TAG, "trying to scroll to branch with null cachedTreeIndex: ${branch.id}")
			scrollToNote = null
			scrollToBranch = branch
			scrollCallback = callbackPosition
			return
		}
		callbackPosition.invoke(pos)
	}

	class TreeItemViewHolder(
		private val binding: ItemTreeNoteBinding,
		itemView: View,
		val onClick: (Branch) -> Unit,
		val onLongClick: (Branch) -> Unit,
		val onToggleExpand: (Branch) -> Unit,
	) :
		RecyclerView.ViewHolder(itemView) {
		fun bind(item: Pair<Branch, Int>) {
			val note = runBlocking { Notes.getNote(item.first.note) }

			// note / folder icon
			val noteIcon = note?.icon()
			if (noteIcon != null && noteIcon != "bx bx-file-blank") {
				binding.noteIcon.text = Icon.getUnicodeCharacter(noteIcon)
			} else {
				binding.noteIcon.text = ""
			}
			binding.label.text = note?.title() ?: item.first.note.rawId()

			// indent the whole row by depth
			val density = itemView.resources.displayMetrics.density
			val indentPx = (item.second * INDENT_DP * density).toInt()
			itemView.setPaddingRelative(indentPx, 0, 0, 0)

			// expand/collapse chevron — only for folders (notes that have children)
			val isFolder = note?.children?.isNotEmpty() == true
			if (isFolder) {
				binding.expandArrow.visibility = View.VISIBLE
				binding.expandArrow.text = if (item.first.expanded) "▾" else "▸"
				binding.expandArrow.setOnClickListener { onToggleExpand(item.first) }
			} else {
				// keep the space so labels line up with folder rows
				binding.expandArrow.visibility = View.INVISIBLE
				binding.expandArrow.text = ""
				binding.expandArrow.setOnClickListener(null)
			}

			binding.label.isLongClickable = true
			binding.label.setOnClickListener { onClick(item.first) }
			binding.label.setOnLongClickListener {
				onLongClick(item.first)
				return@setOnLongClickListener true
			}
		}
	}

	override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): TreeItemViewHolder {
		val binding =
			ItemTreeNoteBinding.inflate(LayoutInflater.from(parent.context), parent, false)
		return TreeItemViewHolder(binding, binding.root, onClick, onLongClick, onToggleExpand)
	}

	override fun onBindViewHolder(holder: TreeItemViewHolder, position: Int) {
		val item = getItem(position)
		holder.bind(item)
		val label = holder.itemView.findViewById<TextView>(R.id.label)
		val icon = holder.itemView.findViewById<TextView>(R.id.note_icon)
		val arrow = holder.itemView.findViewById<TextView>(R.id.expand_arrow)
		// highlight the selected note across the whole row
		if (item.first.note == selectedNote) {
			holder.itemView.setBackgroundColor(
				ContextCompat.getColor(holder.itemView.context, R.color.tree_selected)
			)
			val c = ContextCompat.getColor(holder.itemView.context, R.color.tree_selected_text)
			label.setTextColor(c)
			icon.setTextColor(c)
			arrow.setTextColor(c)
		} else {
			holder.itemView.setBackgroundColor(Color.TRANSPARENT)
			val c = ContextCompat.getColor(holder.itemView.context, R.color.tree_normal_text)
			label.setTextColor(c)
			icon.setTextColor(c)
			arrow.setTextColor(c)
		}
	}

	object TreeItemDiffCallback : DiffUtil.ItemCallback<Pair<Branch, Int>>() {
		override fun areItemsTheSame(
			oldItem: Pair<Branch, Int>,
			newItem: Pair<Branch, Int>
		): Boolean {
			return oldItem == newItem
		}

		override fun areContentsTheSame(
			oldItem: Pair<Branch, Int>,
			newItem: Pair<Branch, Int>
		): Boolean {
			// Branch is mutated in place (e.g. expanded toggled), so old and new
			// wrap the same instance and we cannot detect the change here. Force a
			// rebind of matched rows so the chevron / indentation always reflect
			// current state. New/removed rows still animate via areItemsTheSame.
			return false
		}
	}
}
