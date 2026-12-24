import pika
import json
import time
import easyocr
import numpy as np
from PIL import Image
import re
import os
import sys
from dotenv import load_dotenv

load_dotenv()

AMQP_URL = os.getenv('RABBITMQ_URL')

if not AMQP_URL:
    sys.exit("FATAL: RABBITMQ_URL is not set. Define it in the environment or in ai-service/.env (see .env.example).")

print("Loading AI Model (EasyOCR)... Please wait.")
reader = easyocr.Reader(['tr', 'en'], gpu=False)
print("Model is ready!")

def process_document(ch, method, properties, body):
    print(f"\n[{time.strftime('%X')}] [x] Received new task from queue!")
    
    try:
        message = json.loads(body)
        document_id = message.get("documentId")
        file_path = message.get("filePath")
        
        print(f"Processing Document ID: {document_id}")

        if not os.path.exists(file_path):
            print(f"ERROR: File not found at {file_path}")
            ch.basic_ack(delivery_tag=method.delivery_tag)
            return

        image = Image.open(file_path)
        image_np = np.array(image)

        results = reader.readtext(image_np)
        
        detected_texts = []
        total_confidence = 0
        
        for (bbox, text, prob) in results:
            detected_texts.append(text)
            total_confidence += prob

        average_confidence = 0
        if len(results) > 0:
            average_confidence = total_confidence / len(results)

        raw_text_joined = " ".join(detected_texts)
        
        tc_kimlik_match = re.search(r'\b\d{11}\b', raw_text_joined)
        extracted_id = tc_kimlik_match.group(0) if tc_kimlik_match else "NOT_FOUND"
        
        dates_found = re.findall(r'\b\d{2}[./-]\d{2}[./-]\d{4}\b', raw_text_joined)

        extracted_data = {
            "document_type": "NATIONAL_ID" if tc_kimlik_match else "UNKNOWN_DOCUMENT",
            "confidence_score": round(average_confidence, 2),
            "extracted_identity_number": extracted_id,
            "extracted_dates": dates_found,
            "raw_text": detected_texts
        }

        result_payload = {
            "documentId": document_id,
            "extractedData": extracted_data,
            "status": "VERIFIED" if tc_kimlik_match else "REJECTED"
        }

        ch.basic_publish(
            exchange='',
            routing_key='kyc-document-result-queue',
            body=json.dumps(result_payload)
        )
        print(f"[{time.strftime('%X')}] [v] Analysis complete! Result sent to Java.")

        ch.basic_ack(delivery_tag=method.delivery_tag)

    except Exception as e:
        print(f"Error processing message: {e}")
        ch.basic_ack(delivery_tag=method.delivery_tag)

def main():
    print("Connecting to CloudAMQP...")
    params = pika.URLParameters(AMQP_URL)
    connection = pika.BlockingConnection(params)
    channel = connection.channel()

    channel.queue_declare(queue='kyc-document-request-queue', durable=True)
    channel.queue_declare(queue='kyc-document-result-queue', durable=True)

    channel.basic_qos(prefetch_count=1)
    
    channel.basic_consume(queue='kyc-document-request-queue', on_message_callback=process_document)

    print(' [*] Python AI Worker is successfully connected and waiting for messages. To exit press CTRL+C')
    channel.start_consuming()

if __name__ == '__main__':
    main()