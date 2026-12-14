#!/usr/bin/env python3
"""
BMW E84 CAN Bus & JLY MCU 1302/1311/1312 WebSocket & HTTP Bridge
Connects to physical serial MCU (/dev/ttyUSB0, COM port, or ELM327)
and relays decoded CAN frames to the web dashboard in real time.
"""

import asyncio
import json
import logging
import sys
import serial
import websockets
from http.server import HTTPServer, SimpleHTTPRequestHandler
import threading

logging.basicConfig(level=logging.INFO, format="[CAN BRIDGE] %(asctime)s - %(message)s")

SERIAL_PORT = "/dev/ttyUSB0"
BAUD_RATE = 115200
WS_PORT = 8765
HTTP_PORT = 8080

CLIENTS = set()
ser = None

def init_serial():
    global ser
    try:
        ser = serial.Serial(SERIAL_PORT, BAUD_RATE, timeout=0.1)
        logging.info(f"Puerto Serie CAN abierto con éxito: {SERIAL_PORT} @ {BAUD_RATE} baud")
    except Exception as e:
        logging.warning(f"No se pudo abrir puerto serie {SERIAL_PORT} ({e}). Funcionando en modo escucha WebSocket.")

async def register(websocket):
    CLIENTS.add(websocket)
    logging.info(f"Nuevo cliente dashboard conectado: {websocket.remote_address}")
    try:
        async for message in websocket:
            data = json.loads(message)
            if data.get("type") == "cmd":
                cmd = data.get("command")
                logging.info(f"Comando recibido para MCU: {cmd}")
                if ser and ser.is_open:
                    ser.write((cmd + "\r\n").encode("utf-8"))
    except Exception as e:
        logging.error(f"Error cliente: {e}")
    finally:
        CLIENTS.remove(websocket)

async def broadcast_can_frame(raw_str):
    if CLIENTS:
        await asyncio.gather(*[client.send(raw_str) for client in CLIENTS])

def read_serial_loop(loop):
    while True:
        if ser and ser.is_open and ser.in_waiting > 0:
            try:
                line = ser.readline().decode("utf-8", errors="ignore").strip()
                if line:
                    asyncio.run_coroutine_threadsafe(broadcast_can_frame(line), loop)
            except Exception as e:
                logging.error(f"Error lectura serie: {e}")
        else:
            asyncio.run(asyncio.sleep(0.01))

def start_http_server():
    server_address = ('', HTTP_PORT)
    httpd = HTTPServer(server_address, SimpleHTTPRequestHandler)
    logging.info(f"Servidor Web Dashboard iniciado en http://localhost:{HTTP_PORT}")
    httpd.serve_forever()

async def main():
    init_serial()
    
    # Start HTTP server thread to serve the static dashboard web app
    http_thread = threading.Thread(target=start_http_server, daemon=True)
    http_thread.start()

    # Start WebSocket Server
    async with websockets.serve(register, "0.0.0.0", WS_PORT):
        logging.info(f"Servidor WebSocket CAN iniciado en ws://0.0.0.0:{WS_PORT}")
        await asyncio.Future() # run forever

if __name__ == "__main__":
    asyncio.run(main())
