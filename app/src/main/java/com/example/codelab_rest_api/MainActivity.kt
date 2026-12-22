package com.example.codelab_rest_api

import android.content.Context
import android.content.SharedPreferences
import android.os.Bundle
import android.widget.ArrayAdapter
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.codelab_rest_api.databinding.ActivityMainBinding
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private lateinit var chatAdapter: ChatAdapter
    private var currentMessages: List<ChatMessage> = emptyList()
    private var savedUsername: String = ""
    private var savedUserId: String = ""

    private val colorOptions: List<Pair<String, String>> = listOf(
        "Biru" to "#DBEAFE",
        "Hijau" to "#DCFCE7",
        "Kuning" to "#FEF9C3",
        "Pink" to "#FCE7F3",
        "Ungu" to "#F3E8FF",
        "Oranye" to "#FFEDD5"
    )

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)
        ViewCompat.setOnApplyWindowInsetsListener(binding.main) { v, insets ->
            val systemBars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            v.setPadding(systemBars.left, systemBars.top, systemBars.right, systemBars.bottom)
            insets
        }

        binding.spinnerColor.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            colorOptions.map { it.first }
        )

        val prefs = getSharedPreferences("ChatPrefs", Context.MODE_PRIVATE)

        savedUsername = prefs.getString("username", "") ?: ""
        savedUserId = prefs.getString("userId", "") ?: ""
        val savedColorIndex = prefs.getInt("colorIndex", 0)
        binding.spinnerColor.setSelection(savedColorIndex)

        chatAdapter = ChatAdapter(emptyList(), savedUsername)
        binding.rvChat.apply {
            layoutManager = LinearLayoutManager(this@MainActivity).apply {
                stackFromEnd = true
            }
            adapter = chatAdapter
        }

        updateSessionUI(savedUsername.isNotEmpty())

        binding.btnAuth.setOnClickListener {
            if (savedUsername.isEmpty()) {
                val inputName = binding.etSender.text.toString().trim()
                if (inputName.isEmpty()) {
                    Toast.makeText(
                        this,
                        "Nama tidak boleh kosong",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@setOnClickListener
                }
                loginWithUniqueCheck(inputName, prefs)
            } else {
                logoutUser(prefs)
            }
        }

        lifecycleScope.launch {
            while (isActive) {
                loadMessages()
                delay(3000)
            }
        }

        binding.btnSend.setOnClickListener {
            val text = binding.etMessage.text.toString().trim()
            val selectedColorHex = colorOptions[binding.spinnerColor.selectedItemPosition].second
            if (savedUsername.isNotEmpty() && text.isNotEmpty()) {
                binding.etMessage.text.clear()
                sendNewMessage(savedUsername, text, selectedColorHex)
            }
        }
    }

    private fun loginWithUniqueCheck(inputName: String, prefs: SharedPreferences) {
        binding.btnAuth.isEnabled = false
        binding.btnAuth.text = "Cek..."
        lifecycleScope.launch {
            try {
                val isTaken = ChatClient.service.getActiveUsers()
                    .any { it.username.equals(inputName, ignoreCase = true) }
                if (isTaken) {
                    Toast.makeText(
                        this@MainActivity,
                        "Nickname sudah dipakai",
                        Toast.LENGTH_SHORT
                    ).show()
                    return@launch
                }
                val user = ChatClient.service.registerUser(ActiveUser(username = inputName))
                savedUsername = user.username
                savedUserId = user.id.orEmpty()
                prefs.edit {
                    putString("username", savedUsername)
                    putString("userId", savedUserId)
                    putInt("colorIndex", binding.spinnerColor.selectedItemPosition)
                }
                chatAdapter.updateData(currentMessages, savedUsername)
            } catch (e: Exception) {
                Toast.makeText(
                    this@MainActivity,
                    "Gagal: ${e.localizedMessage}",
                    Toast.LENGTH_SHORT
                ).show()
            } finally {
                binding.btnAuth.isEnabled = true
                updateSessionUI(savedUsername.isNotEmpty())
            }
        }
    }

    private fun logoutUser(prefs: SharedPreferences) {
        binding.btnAuth.isEnabled = false
        lifecycleScope.launch {
            try {
                if (savedUserId.isNotEmpty()) {
                    ChatClient.service.removeUser(savedUserId)
                }
            } catch (e: Exception) {
                // Ignore error on logout
            } finally {
                savedUsername = ""
                savedUserId = ""
                prefs.edit().remove("username").remove("userId").apply()
                binding.etSender.text.clear()
                binding.btnAuth.isEnabled = true
                updateSessionUI(isLoggedIn = false)
                chatAdapter.updateData(currentMessages, "")
            }
        }
    }

    private fun updateSessionUI(isLoggedIn: Boolean) {
        if (isLoggedIn) {
            binding.etSender.setText(savedUsername)
            binding.etSender.isEnabled = false
            binding.btnAuth.text = "Keluar"
            binding.etMessage.isEnabled = true
            binding.btnSend.isEnabled = true
        } else {
            binding.etSender.isEnabled = true
            binding.btnAuth.text = "Mulai"
            binding.etMessage.isEnabled = false
            binding.btnSend.isEnabled = false
        }
    }

    private suspend fun loadMessages() {
        try {
            val messages = ChatClient.service.getMessages()
            if (messages != currentMessages) {
                currentMessages = messages
                chatAdapter.updateData(currentMessages, savedUsername)
                if (currentMessages.isNotEmpty()) {
                    binding.rvChat.scrollToPosition(currentMessages.size - 1)
                }
            }
        } catch (e: Exception) {
            // Ignore transient polling error
        }
    }

    private fun sendNewMessage(sender: String, message: String, colorHex: String) {
        lifecycleScope.launch {
            try {
                val newMsg = ChatMessage(
                    sender = sender,
                    message = message,
                    color = colorHex
                )
                ChatClient.service.sendMessage(newMsg)
                loadMessages()
            } catch (e: Exception) {
                Toast.makeText(
                    this@MainActivity,
                    "Gagal kirim: ${e.localizedMessage}",
                    Toast.LENGTH_SHORT
                ).show()
            }
        }
    }
}
