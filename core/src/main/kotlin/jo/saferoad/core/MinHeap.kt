package jo.saferoad.core

/** Binary heap of (priority, int) pairs without boxing. */
internal class MinHeap {
    private var priorities = DoubleArray(1024)
    private var values = IntArray(1024)
    private var size = 0

    fun isEmpty() = size == 0
    fun peekPriority() = priorities[0]

    fun add(priority: Double, value: Int) {
        if (size == priorities.size) {
            priorities = priorities.copyOf(size * 2)
            values = values.copyOf(size * 2)
        }
        var i = size++
        while (i > 0) {
            val parent = (i - 1) / 2
            if (priorities[parent] <= priority) break
            priorities[i] = priorities[parent]
            values[i] = values[parent]
            i = parent
        }
        priorities[i] = priority
        values[i] = value
    }

    fun poll(): Int {
        val top = values[0]
        val priority = priorities[--size]
        val value = values[size]
        var i = 0
        while (true) {
            var child = 2 * i + 1
            if (child >= size) break
            if (child + 1 < size && priorities[child + 1] < priorities[child]) child++
            if (priorities[child] >= priority) break
            priorities[i] = priorities[child]
            values[i] = values[child]
            i = child
        }
        priorities[i] = priority
        values[i] = value
        return top
    }
}
